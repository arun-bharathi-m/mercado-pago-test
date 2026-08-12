package br.com.mercadopago.facades.impl;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Required;

import de.hybris.platform.commerceservices.order.CommerceCheckoutService;
import de.hybris.platform.order.CartService;
import de.hybris.platform.servicelayer.model.ModelService;

import br.com.mercadopago.core.service.MPInstallmentOption;
import br.com.mercadopago.core.service.MPInstallmentRuleService;
import br.com.mercadopago.core.service.MPPaymentService;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentContext.CardLeg;
import br.com.mercadopago.core.strategy.MPPaymentResult;
import br.com.mercadopago.facades.MPPaymentFacade;
import br.com.mercadopago.facades.data.MPInstallmentData;
import br.com.mercadopago.facades.data.MPPaymentRequestData;
import br.com.mercadopago.facades.data.MPPaymentRequestData.MPCardLegData;
import br.com.mercadopago.facades.data.MPPaymentResponseData;

/**
 * Default {@link MPPaymentFacade}. Pure orchestration/mapping — all business
 * logic lives in the core services.
 */
public class MPPaymentFacadeImpl implements MPPaymentFacade
{
        private static final Logger LOG = LogManager.getLogger(MPPaymentFacadeImpl.class);

        private MPPaymentService mpPaymentService;
        private MPInstallmentRuleService installmentRuleService;
        private CartService cartService;
        private CommerceCheckoutService checkoutService;
        private ModelService modelService;

        @Override
        public List<MPInstallmentData> getInstallmentOptions(final String bin, final BigDecimal amount,
                        final String currency)
        {
                final String ccy = StringUtils.defaultIfBlank(currency, "BRL");
                final List<MPInstallmentOption> options =
                                installmentRuleService.getInstallmentOptions(bin, amount, ccy);
                final List<MPInstallmentData> result = new ArrayList<>(options.size());
                for (final MPInstallmentOption o : options)
                {
                        final MPInstallmentData data = new MPInstallmentData();
                        data.setInstallments(o.getInstallments());
                        data.setInstallmentAmount(o.getInstallmentAmount());
                        data.setTotalAmount(o.getTotalAmount());
                        data.setInterestFree(o.isInterestFree());
                        data.setMonthlyInterestRate(o.getMonthlyInterestRate());
                        data.setLabel(buildLabel(o, ccy));
                        result.add(data);
                }
                return result;
        }

        @Override
        public MPPaymentResponseData createPayment(final MPPaymentRequestData request)
        {
                validate(request);
                final MPPaymentContext ctx = toContext(request);
                LOG.info("Facade creating {} payment for order {} amount {}",
                                request.getPaymentMethod(), request.getOrderCode(), request.getAmount());
                final MPPaymentResult result = mpPaymentService.createPayment(request.getPaymentMethod(), ctx);
                return toResponse(result);
        }

        @Override
        public MPPaymentResponseData getPaymentStatus(final String paymentId)
        {
                return toResponse(mpPaymentService.getPaymentStatus(paymentId));
        }

        protected MPPaymentContext toContext(final MPPaymentRequestData request)
        {
                final MPPaymentContext ctx = new MPPaymentContext();
                ctx.setOrderCode(request.getOrderCode());
                ctx.setAmount(request.getAmount());
                ctx.setCurrency(StringUtils.defaultIfBlank(request.getCurrency(), "BRL"));
                ctx.setPayerEmail(request.getPayerEmail());
                ctx.setPayerDocumentType(request.getPayerDocumentType());
                ctx.setPayerDocumentNumber(request.getPayerDocumentNumber());
                ctx.setCardToken(request.getCardToken());
                ctx.setCardBin(request.getCardBin());
                ctx.setInstallments(request.getInstallments() == null ? Integer.valueOf(1) : request.getInstallments());
                ctx.setIssuerId(request.getIssuerId());
                ctx.setPaymentMethodId(request.getPaymentMethodId());

                if (request.getCardLegs() != null)
                {
                        for (final MPCardLegData legData : request.getCardLegs())
                        {
                                final CardLeg leg = new CardLeg();
                                leg.setCardToken(legData.getCardToken());
                                leg.setCardBin(legData.getCardBin());
                                leg.setAmount(legData.getAmount());
                                leg.setInstallments(legData.getInstallments() == null ? Integer.valueOf(1)
                                                : legData.getInstallments());
                                leg.setIssuerId(legData.getIssuerId());
                                leg.setPaymentMethodId(legData.getPaymentMethodId());
                                ctx.getCardLegs().add(leg);
                        }
                }
                return ctx;
        }

        protected MPPaymentResponseData toResponse(final MPPaymentResult result)
        {
                final MPPaymentResponseData data = new MPPaymentResponseData();
                data.setPaymentId(result.getPaymentId());
                data.setStatus(result.getStatus());
                data.setStatusDetail(result.getStatusDetail());
                data.setApproved(result.isApproved());
                data.setPending(result.isPending());
                data.setPixQrCode(result.getPixQrCode());
                data.setPixQrCodeBase64(result.getPixQrCodeBase64());
                data.setBoletoUrl(result.getBoletoUrl());
                data.setBoletoBarcode(result.getBoletoBarcode());
                data.setExpiresAt(result.getExpiresAt());
                data.setLegPaymentIds(new ArrayList<>(result.getLegPaymentIds()));
                data.setRedirectUrl(result.getRedirectUrl());
                return data;
        }

        protected String buildLabel(final MPInstallmentOption o, final String currency)
        {
                final String symbol = "BRL".equals(currency) ? "R$ " : currency + " ";
                final String base = o.getInstallments() + "x of " + symbol + o.getInstallmentAmount();
                return o.isInterestFree() ? base + " interest-free"
                                : base + " (total " + symbol + o.getTotalAmount() + ")";
        }

        protected void validate(final MPPaymentRequestData request)
        {
                if (request == null)
                {
                        throw new IllegalArgumentException("Payment request must not be null");
                }
                if (StringUtils.isBlank(request.getPaymentMethod()))
                {
                        throw new IllegalArgumentException("Payment method is required");
                }
                if (request.getAmount() == null || request.getAmount().signum() <= 0)
                {
                        throw new IllegalArgumentException("A positive amount is required");
                }
        }

        @Required
        public void setMpPaymentService(final MPPaymentService mpPaymentService)
        {
                this.mpPaymentService = mpPaymentService;
        }

        @Required
        public void setInstallmentRuleService(final MPInstallmentRuleService installmentRuleService)
        {
                this.installmentRuleService = installmentRuleService;
        }

        public void setCartService(final CartService cartService)
        {
                this.cartService = cartService;
        }

        public void setCheckoutService(final CommerceCheckoutService checkoutService)
        {
                this.checkoutService = checkoutService;
        }

        public void setModelService(final ModelService modelService)
        {
                this.modelService = modelService;
        }
}
