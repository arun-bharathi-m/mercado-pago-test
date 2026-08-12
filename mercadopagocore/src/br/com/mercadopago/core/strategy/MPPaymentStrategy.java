package br.com.mercadopago.core.strategy;

/**
 * Strategy encapsulating the request-building and API orchestration for a single
 * Mercado Pago payment method (PIX, credit/debit card, boleto, multi-card, ...).
 * <p>
 * The {@code MPPaymentService} selects the right strategy by
 * {@code MPPaymentMethod} and delegates payment creation to it.
 */
public interface MPPaymentStrategy
{
	/**
	 * The payment method enum code this strategy handles (e.g. {@code PIX}).
	 */
	String getSupportedMethod();

	/**
	 * Executes the payment against Mercado Pago.
	 *
	 * @param context payment input (amount, payer, tokens, legs...)
	 * @return the resolved payment result
	 * @throws br.com.mercadopago.core.exception.MercadoPagoException on failure
	 */
	MPPaymentResult authorize(MPPaymentContext context);
}
