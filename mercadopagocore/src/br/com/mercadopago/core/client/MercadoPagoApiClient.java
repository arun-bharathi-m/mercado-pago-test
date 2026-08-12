package br.com.mercadopago.core.client;

import java.util.Map;

/**
 * Thin transport abstraction over the Mercado Pago REST API (Checkout API v1 / payments).
 * Implementations own authentication, retries, idempotency and (de)serialization.
 */
public interface MercadoPagoApiClient
{
	/**
	 * Creates a payment ({@code POST /v1/payments}).
	 *
	 * @param body           the payment request payload
	 * @param idempotencyKey unique key so retries do not double-charge
	 * @return parsed JSON response as a map
	 */
	Map<String, Object> createPayment(Map<String, Object> body, String idempotencyKey);

	/**
	 * Retrieves a payment ({@code GET /v1/payments/{id}}).
	 */
	Map<String, Object> getPayment(String paymentId);

	/**
	 * Cancels/voids a payment ({@code PUT /v1/payments/{id}} with status=cancelled).
	 * Used as the compensating action in the multi-card saga.
	 */
	Map<String, Object> cancelPayment(String paymentId, String idempotencyKey);

	/**
	 * Refunds a payment fully ({@code POST /v1/payments/{id}/refunds}).
	 */
	Map<String, Object> refundPayment(String paymentId, String idempotencyKey);
}
