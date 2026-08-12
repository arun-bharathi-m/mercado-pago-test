package br.com.mercadopago.core.dao.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Required;

import de.hybris.platform.servicelayer.search.FlexibleSearchService;
import de.hybris.platform.servicelayer.search.SearchResult;

import br.com.mercadopago.core.dao.MPInstallmentRuleDao;
import br.com.mercadopago.core.model.MPInstallmentRuleModel;

/**
 * FlexibleSearch backed implementation. All active rules for the currency are
 * fetched once and prefix-matched in memory (the rule set is tiny), which keeps
 * the SQL simple and avoids brittle LIKE expressions across DB dialects.
 */
public class DefaultMPInstallmentRuleDao implements MPInstallmentRuleDao
{
	private static final String QUERY =
			"SELECT {pk} FROM {MPInstallmentRule} WHERE {active} = ?active AND {currency} = ?currency";

	private FlexibleSearchService flexibleSearchService;

	@Override
	public List<MPInstallmentRuleModel> findMatchingRules(final String bin, final String currency)
	{
		final de.hybris.platform.servicelayer.search.FlexibleSearchQuery query =
				new de.hybris.platform.servicelayer.search.FlexibleSearchQuery(QUERY);
		query.addQueryParameter("active", Boolean.TRUE);
		query.addQueryParameter("currency", StringUtils.defaultIfBlank(currency, "BRL"));

		final SearchResult<MPInstallmentRuleModel> result = flexibleSearchService.search(query);
		final List<MPInstallmentRuleModel> all = new ArrayList<>(result.getResult());

		final String safeBin = StringUtils.trimToEmpty(bin);
		final List<MPInstallmentRuleModel> matches = new ArrayList<>();
		for (final MPInstallmentRuleModel rule : all)
		{
			final String prefix = StringUtils.trimToEmpty(rule.getBinPrefix());
			if (prefix.isEmpty() || safeBin.startsWith(prefix))
			{
				matches.add(rule);
			}
		}

		// most specific (longest prefix) and highest priority first
		matches.sort(Comparator
				.comparing((MPInstallmentRuleModel r) -> r.getPriority() == null ? 0 : r.getPriority())
				.thenComparing(r -> StringUtils.length(r.getBinPrefix()))
				.reversed());

		return Collections.unmodifiableList(matches);
	}

	@Required
	public void setFlexibleSearchService(final FlexibleSearchService flexibleSearchService)
	{
		this.flexibleSearchService = flexibleSearchService;
	}
}
