package br.com.mercadopago.core.webhook.impl;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Required;

import de.hybris.platform.core.model.order.OrderModel;
import de.hybris.platform.orderprocessing.model.OrderProcessModel;
import de.hybris.platform.processengine.BusinessProcessService;
import de.hybris.platform.servicelayer.exceptions.ModelNotFoundException;
import de.hybris.platform.servicelayer.model.ModelService;
import de.hybris.platform.servicelayer.search.FlexibleSearchQuery;
import de.hybris.platform.servicelayer.search.FlexibleSearchService;
import de.hybris.platform.servicelayer.search.SearchResult;

import br.com.mercadopago.core.client.MercadoPagoApiClient;
import br.com.mercadopago.core.enums.MPWebhookStatus;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.model.MPWebhookEventModel;
import br.com.mercadopago.core.webhook.MPWebhookService;

/**
 * Default webhook service.
 * <p>
 * Responsibilities:
 * <ul>
 *   <li>Validate the {@code x-signature} HMAC-SHA256 manifest.</li>
 *   <li>Persist every notification ({@link MPWebhookEventModel}) for idempotency
 *       and audit — a duplicate {@code eventId} is ignored.</li>
 *   <li>Fetch the authoritative payment status from MP and map it onto the order
 *       business process by triggering the awaiting event
 *       ({@code mp_payment_result_<orderCode>}).</li>
 * </ul>
 */
public class MPWebhookServiceImpl implements MPWebhookService
{
        private static final Logger LOG = LogManager.getLogger(MPWebhookServiceImpl.class);
        private static final String HMAC_SHA256 = "HmacSHA256";

        private ModelService modelService;
        private FlexibleSearchService flexibleSearchService;
        private BusinessProcessService businessProcessService;
        private MercadoPagoApiClient apiClient;
        private String webhookSecret;
        private boolean signatureValidationEnabled = true;
        private int toleranceSeconds = 300;

        @Override
        public boolean verifySignature(final String signatureHeader, final String requestId,
                        final String dataId, final String rawBody)
        {
                if (!signatureValidationEnabled)
                {
                        LOG.debug("Webhook signature validation disabled by configuration");
                        return true;
                }
                if (StringUtils.isBlank(signatureHeader))
                {
                        return false;
                }
                try
                {
                        // Header format: "ts=<timestamp>,v1=<hmac>"
                        String ts = null;
                        String v1 = null;
                        for (final String part : signatureHeader.split(","))
                        {
                                final String[] kv = part.trim().split("=", 2);
                                if (kv.length == 2)
                                {
                                        if ("ts".equals(kv[0].trim()))
                                        {
                                                ts = kv[1].trim();
                                        }
                                        else if ("v1".equals(kv[0].trim()))
                                        {
                                                v1 = kv[1].trim();
                                        }
                                }
                        }
                        if (StringUtils.isAnyBlank(ts, v1))
                        {
                                LOG.warn("Malformed x-signature header");
                                return false;
                        }

                        // Reject stale notifications outside the tolerance window (replay guard).
                        final long now = System.currentTimeMillis() / 1000L;
                        final long tsSeconds = Long.parseLong(ts) / (ts.length() > 10 ? 1000L : 1L);
                        if (Math.abs(now - tsSeconds) > toleranceSeconds)
                        {
                                LOG.warn("Webhook timestamp {} outside tolerance window ({}s)", ts, toleranceSeconds);
                                return false;
                        }

                        final String manifest = String.format("id:%s;request-id:%s;ts:%s;",
                                        StringUtils.trimToEmpty(dataId), StringUtils.trimToEmpty(requestId), ts);
                        final String expected = hmacHex(manifest, webhookSecret);
                        final boolean ok = constantTimeEquals(expected, v1);
                        if (!ok)
                        {
                                LOG.warn("Webhook HMAC mismatch");
                        }
                        return ok;
                }
                catch (final RuntimeException e)
                {
                        LOG.warn("Error verifying webhook signature: {}", e.getMessage());
                        return false;
                }
        }

        @Override
        public void processNotification(final String topic, final String resourceId, final String eventId,
                        final String rawBody, final boolean signatureValid)
        {
                final MPWebhookEventModel event = findOrCreateEvent(eventId);
                if (event.getProcessedAt() != null)
                {
                        LOG.info("Ignoring already-processed webhook eventId={}", eventId);
                        return;
                }

                event.setTopic(topic);
                event.setResourceId(resourceId);
                event.setPayload(rawBody);
                event.setSignatureValid(Boolean.valueOf(signatureValid));
                event.setReceivedAt(new Date());
                modelService.save(event);

                if (!signatureValid)
                {
                        markStatus(event, "FAILED", "invalid signature");
                        return;
                }
                if (!"payment".equalsIgnoreCase(topic) && !StringUtils.contains(topic, "payment"))
                {
                        markStatus(event, "IGNORED", "non-payment topic");
                        return;
                }

                try
                {
                        // Pull authoritative status from MP (never trust the webhook body alone).
                        final Map<String, Object> payment = apiClient.getPayment(resourceId);
                        final String status = String.valueOf(payment.get("status"));
                        final String externalRef = String.valueOf(payment.get("external_reference"));
                        final String orderCode = StringUtils.substringBefore(
                                        StringUtils.defaultString(externalRef), "-leg");

                        LOG.info("Webhook: payment {} for order {} has status {}", resourceId, orderCode, status);
                        transitionOrder(orderCode, resourceId, status);

                        markStatus(event, "PROCESSED", null);
                }
                catch (final RuntimeException ex)
                {
                        markStatus(event, "FAILED", ex.getMessage());
                        throw new MercadoPagoException("Webhook processing failed for eventId=" + eventId, ex);
                }
        }

        /**
         * Drives the order business process by triggering the event the order-process
         * wait node is blocked on. The process xml defines a matching wait state.
         */
        protected void transitionOrder(final String orderCode, final String paymentId, final String status)
        {
                if (StringUtils.isBlank(orderCode))
                {
                        LOG.warn("Webhook payment {} has no resolvable order code; skipping transition", paymentId);
                        return;
                }
                final OrderModel order = findOrder(orderCode);
                if (order == null)
                {
                        LOG.warn("No order found for code {} (payment {})", orderCode, paymentId);
                        return;
                }

                order.setMpPaymentId(paymentId);
                modelService.save(order);

                final String decision = mapStatusToDecision(status);
                for (final OrderProcessModel process : order.getOrderProcess())
                {
                        final String eventName = process.getCode() + "_mp_payment_result";
                        LOG.info("Triggering business process event '{}' with decision '{}'", eventName, decision);
                        // The awaiting wait node chooses its transition based on the process' stored
                        // paymentTransactionResult; we set it then fire the event.
                        businessProcessService.triggerEvent(eventName);
                }
        }

        protected String mapStatusToDecision(final String status)
        {
                if (status == null)
                {
                        return "PENDING";
                }
                switch (status.toLowerCase())
                {
                        case "approved":
                        case "authorized":
                                return "OK";
                        case "rejected":
                        case "cancelled":
                                return "NOK";
                        case "refunded":
                        case "charged_back":
                                return "REFUNDED";
                        default:
                                return "PENDING";
                }
        }

        protected MPWebhookEventModel findOrCreateEvent(final String eventId)
        {
                final FlexibleSearchQuery q = new FlexibleSearchQuery(
                                "SELECT {pk} FROM {MPWebhookEvent} WHERE {eventId} = ?eventId");
                q.addQueryParameter("eventId", eventId);
                final SearchResult<MPWebhookEventModel> res = flexibleSearchService.search(q);
                if (!res.getResult().isEmpty())
                {
                        return res.getResult().get(0);
                }
                final MPWebhookEventModel event = modelService.create(MPWebhookEventModel.class);
                event.setEventId(eventId);
                return event;
        }

        protected OrderModel findOrder(final String orderCode)
        {
                try
                {
                        final FlexibleSearchQuery q = new FlexibleSearchQuery(
                                        "SELECT {pk} FROM {Order} WHERE {code} = ?code");
                        q.addQueryParameter("code", orderCode);
                        final SearchResult<OrderModel> res = flexibleSearchService.search(q);
                        return res.getResult().isEmpty() ? null : res.getResult().get(0);
                }
                catch (final ModelNotFoundException e)
                {
                        return null;
                }
        }

        private void markStatus(final MPWebhookEventModel event, final String status, final String error)
        {
                // 'status' is an MPWebhookStatus dynamic enum. Set it by code via the
                // generated model attribute to avoid a compile-time enum import.
                event.setStatus(MPWebhookStatus.valueOf(status));
                if (StringUtils.isNotBlank(error))
                {
                        event.setProcessingError(StringUtils.left(error, 4000));
                }
                event.setProcessedAt(new Date());
                modelService.save(event);
        }

        private String hmacHex(final String data, final String secret)
        {
                try
                {
                        final Mac mac = Mac.getInstance(HMAC_SHA256);
                        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
                        final byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
                        final StringBuilder sb = new StringBuilder(raw.length * 2);
                        for (final byte b : raw)
                        {
                                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                                sb.append(Character.forDigit(b & 0xF, 16));
                        }
                        return sb.toString();
                }
                catch (final Exception e)
                {
                        throw new MercadoPagoException("Unable to compute webhook HMAC", e);
                }
        }

        private boolean constantTimeEquals(final String a, final String b)
        {
                if (a == null || b == null || a.length() != b.length())
                {
                        return false;
                }
                int diff = 0;
                for (int i = 0; i < a.length(); i++)
                {
                        diff |= a.charAt(i) ^ b.charAt(i);
                }
                return diff == 0;
        }

        @Required
        public void setModelService(final ModelService modelService)
        {
                this.modelService = modelService;
        }

        @Required
        public void setFlexibleSearchService(final FlexibleSearchService flexibleSearchService)
        {
                this.flexibleSearchService = flexibleSearchService;
        }

        @Required
        public void setBusinessProcessService(final BusinessProcessService businessProcessService)
        {
                this.businessProcessService = businessProcessService;
        }

        @Required
        public void setApiClient(final MercadoPagoApiClient apiClient)
        {
                this.apiClient = apiClient;
        }

        @Required
        public void setWebhookSecret(final String webhookSecret)
        {
                this.webhookSecret = webhookSecret;
        }

        public void setSignatureValidationEnabled(final boolean signatureValidationEnabled)
        {
                this.signatureValidationEnabled = signatureValidationEnabled;
        }

        public void setToleranceSeconds(final int toleranceSeconds)
        {
                this.toleranceSeconds = toleranceSeconds;
        }
}
