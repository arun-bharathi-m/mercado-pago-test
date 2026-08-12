package br.com.mercadopago.core.webhook;

/**
 * Handles inbound Mercado Pago webhook notifications: signature validation,
 * idempotent persistence and driving the order business process forward.
 */
public interface MPWebhookService
{
	/**
	 * Verifies the {@code x-signature} header against the configured secret using
	 * the Mercado Pago signature scheme ({@code ts} + {@code v1} HMAC-SHA256 over
	 * the manifest {@code id:<dataId>;request-id:<requestId>;ts:<ts>;}).
	 *
	 * @return {@code true} when the signature is valid (or validation is disabled)
	 */
	boolean verifySignature(String signatureHeader, String requestId, String dataId, String rawBody);

	/**
	 * Processes a notification idempotently.
	 *
	 * @param topic     notification topic (e.g. {@code payment})
	 * @param resourceId referenced resource id (payment id)
	 * @param eventId   unique notification id used for idempotency
	 * @param rawBody   raw JSON body (persisted for audit)
	 * @param signatureValid whether the signature check passed
	 */
	void processNotification(String topic, String resourceId, String eventId, String rawBody,
			boolean signatureValid);
}
