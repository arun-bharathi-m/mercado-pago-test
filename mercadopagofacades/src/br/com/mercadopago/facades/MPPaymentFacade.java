package br.com.mercadopago.facades;

import java.math.BigDecimal;
import java.util.List;

import br.com.mercadopago.facades.data.MPInstallmentData;
import br.com.mercadopago.facades.data.MPPaymentRequestData;
import br.com.mercadopago.facades.data.MPPaymentResponseData;

/**
 * Storefront-facing facade orchestrating Mercado Pago payments. Maps DTOs to the
 * core service layer and hides model/servicelayer details from web controllers.
 */
public interface MPPaymentFacade
{
	/**
	 * Returns the installment options offered for a BIN and amount.
	 *
	 * @param bin      card BIN (6-8 digits)
	 * @param amount   order total
	 * @param currency ISO currency (defaults to BRL when blank)
	 */
	List<MPInstallmentData> getInstallmentOptions(String bin, BigDecimal amount, String currency);

	/**
	 * Creates a payment for the current checkout using the supplied request data.
	 */
	MPPaymentResponseData createPayment(MPPaymentRequestData request);

	/**
	 * Retrieves the latest status for a previously created payment.
	 */
	MPPaymentResponseData getPaymentStatus(String paymentId);
}
