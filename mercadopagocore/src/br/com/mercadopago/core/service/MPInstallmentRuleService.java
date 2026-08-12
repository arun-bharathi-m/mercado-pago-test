package br.com.mercadopago.core.service;

import java.math.BigDecimal;
import java.util.List;

/**
 * BIN-based installment engine.
 * <p>
 * Given a card BIN and the order total, resolves the most specific active
 * {@code MPInstallmentRule} and produces the list of installment options the
 * storefront may display, honouring:
 * <ul>
 *   <li>the rule's maximum installment count,</li>
 *   <li>the interest-free tier,</li>
 *   <li>the monthly interest rate (compound / "price table") beyond that tier, and</li>
 *   <li>the minimum amount per installment (which further caps the count).</li>
 * </ul>
 */
public interface MPInstallmentRuleService
{
	/**
	 * Computes the installment options offered for a purchase.
	 *
	 * @param bin      card BIN (6-8 digits); {@code null}/blank falls back to defaults
	 * @param amount   order total (must be &gt; 0)
	 * @param currency ISO currency (e.g. BRL)
	 * @return ordered list from 1 installment up to the allowed maximum
	 */
	List<MPInstallmentOption> getInstallmentOptions(String bin, BigDecimal amount, String currency);

	/**
	 * Resolves the maximum number of installments allowed for the given BIN/amount.
	 */
	int getMaxInstallments(String bin, BigDecimal amount, String currency);

	/**
	 * Validates that a client-requested installment count is actually allowed.
	 *
	 * @throws br.com.mercadopago.core.exception.MercadoPagoException when not allowed
	 */
	void validateInstallments(String bin, BigDecimal amount, String currency, int requestedInstallments);
}
