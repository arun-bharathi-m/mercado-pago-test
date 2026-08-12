package br.com.mercadopago.core.service;

import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Entry point for creating and querying Mercado Pago payments. Delegates the
 * method-specific request building to the registered {@code MPPaymentStrategy}
 * and normalizes the outcome.
 */
public interface MPPaymentService
{
	/**
	 * Creates a payment for the given method.
	 *
	 * @param method  the {@code MPPaymentMethod} enum code (PIX, CREDIT_CARD, ...)
	 * @param context payment input
	 * @return the payment result
	 * @throws br.com.mercadopago.core.exception.MercadoPagoException on failure or unsupported method
	 */
	MPPaymentResult createPayment(String method, MPPaymentContext context);

	/**
	 * Fetches the latest status of a payment from Mercado Pago.
	 */
	MPPaymentResult getPaymentStatus(String paymentId);

	/**
	 * Refunds a previously approved payment.
	 */
	MPPaymentResult refund(String paymentId);
}
