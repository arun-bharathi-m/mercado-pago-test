package br.com.mercadopago.core.dao;

import java.util.List;

import br.com.mercadopago.core.model.MPInstallmentRuleModel;

/**
 * Data access for {@link MPInstallmentRuleModel}s used by the installment engine.
 */
public interface MPInstallmentRuleDao
{
	/**
	 * Returns all active rules whose BIN prefix is a prefix of the supplied BIN
	 * (plus catch-all rules with an empty prefix), ordered by descending priority
	 * and then by descending prefix length (most specific first).
	 *
	 * @param bin      the card BIN (6-8 digits); may be {@code null}
	 * @param currency ISO currency code (e.g. BRL)
	 * @return matching rules, most specific / highest priority first
	 */
	List<MPInstallmentRuleModel> findMatchingRules(String bin, String currency);
}
