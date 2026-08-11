package br.com.mercadopago.core.webhook;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.stream.Collectors;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Public webhook endpoint that Mercado Pago calls on payment state changes.
 * <p>
 * Mounted at {@code /mercadopagocore/webhook/mercadopago}. Always returns
 * HTTP 200 quickly once the event has been accepted so Mercado Pago does not
 * retry unnecessarily; genuine processing failures are persisted and returned
 * as 5xx so MP retries per its backoff policy.
 */
@RestController
@RequestMapping("/webhook")
public class MPWebhookController
{
	private static final Logger LOG = LogManager.getLogger(MPWebhookController.class);
	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Resource(name = "mpWebhookService")
	private MPWebhookService mpWebhookService;

	/**
	 * Receives a Mercado Pago notification. Query params {@code type}/{@code topic}
	 * and {@code data.id}/{@code id} follow the MP notification contract.
	 */
	@PostMapping(value = "/mercadopago")
	public ResponseEntity<String> onNotification(
			@RequestHeader(value = "x-signature", required = false) final String signature,
			@RequestHeader(value = "x-request-id", required = false) final String requestId,
			@RequestParam(value = "type", required = false) final String type,
			@RequestParam(value = "topic", required = false) final String topic,
			@RequestParam(value = "id", required = false) final String queryId,
			@RequestParam(value = "data.id", required = false) final String dataId,
			final HttpServletRequest request)
	{
		final String rawBody = readBody(request);
		final String effectiveTopic = StringUtils.defaultIfBlank(type, topic);
		String resourceId = StringUtils.defaultIfBlank(dataId, queryId);
		String eventId = requestId;

		// Body may also carry id / data.id — prefer explicit body values when present.
		try
		{
			if (StringUtils.isNotBlank(rawBody))
			{
				final JsonNode node = MAPPER.readTree(rawBody);
				if (node.hasNonNull("data") && node.get("data").hasNonNull("id"))
				{
					resourceId = node.get("data").get("id").asText();
				}
				if (StringUtils.isBlank(eventId) && node.hasNonNull("id"))
				{
					eventId = node.get("id").asText();
				}
			}
		}
		catch (final IOException e)
		{
			LOG.warn("Unparseable Mercado Pago webhook body: {}", e.getMessage());
		}

		if (StringUtils.isBlank(eventId))
		{
			eventId = effectiveTopic + ":" + resourceId; // fallback dedup key
		}

		LOG.info("Received MP webhook topic={} resourceId={} eventId={}", effectiveTopic, resourceId, eventId);

		final boolean signatureValid = mpWebhookService.verifySignature(signature, requestId, resourceId, rawBody);
		if (!signatureValid)
		{
			LOG.warn("MP webhook signature invalid for eventId={}", eventId);
			// Persist for audit but reject so MP does not treat it as delivered.
			mpWebhookService.processNotification(effectiveTopic, resourceId, eventId, rawBody, false);
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("invalid signature");
		}

		try
		{
			mpWebhookService.processNotification(effectiveTopic, resourceId, eventId, rawBody, true);
			return ResponseEntity.ok("ok");
		}
		catch (final RuntimeException ex)
		{
			LOG.error("Failed to process MP webhook eventId={}: {}", eventId, ex.getMessage(), ex);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("processing error");
		}
	}

	private String readBody(final HttpServletRequest request)
	{
		try (BufferedReader reader = request.getReader())
		{
			return reader == null ? "" : reader.lines().collect(Collectors.joining("\n"));
		}
		catch (final IOException e)
		{
			LOG.warn("Could not read MP webhook body: {}", e.getMessage());
			return "";
		}
	}
}
