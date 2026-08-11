package br.com.mercadopago.core.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Required;

import br.com.mercadopago.core.dao.MPInstallmentRuleDao;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.model.MPInstallmentRuleModel;
import br.com.mercadopago.core.service.MPInstallmentOption;
import br.com.mercadopago.core.service.MPInstallmentRuleService;

/**
 * Default installment engine.
 *
 * <p>Interest for installments beyond the interest-free tier is computed with the
 * standard "Price/PMT" amortization formula:
 * <pre>
 *   PMT = PV * i / (1 - (1 + i)^-n)
 * </pre>
 * where {@code PV} is the order total, {@code i} the monthly rate and {@code n}
 * the installment count. Interest-free installments are a straight division.</p>
 */
public class MPInstallmentRuleServiceImpl implements MPInstallmentRuleService
{
	private static final Logger LOG = LogManager.getLogger(MPInstallmentRuleServiceImpl.class);
	private static final int MONEY_SCALE = 2;

	private MPInstallmentRuleDao installmentRuleDao;
	private int defaultMaxInstallments = 12;
	private int defaultInterestFreeMax = 1;
	private double defaultMinAmountPerInstallment = 5.0d;

	@Override
	public List<MPInstallmentOption> getInstallmentOptions(final String bin, final BigDecimal amount,
			final String currency)
	{
		validateAmount(amount);
		final ResolvedRule rule = resolveRule(bin, amount, currency);
		final int maxByCount = rule.maxInstallments;
		final int maxByMinAmount = maxInstallmentsByMinAmount(amount, rule.minAmountPerInstallment);
		final int max = Math.max(1, Math.min(maxByCount, maxByMinAmount));

		final List<MPInstallmentOption> options = new ArrayList<>(max);
		for (int n = 1; n <= max; n++)
		{
			final boolean interestFree = n <= rule.interestFreeInstallments || rule.monthlyRate.signum() == 0;
			final BigDecimal total;
			final BigDecimal perInstallment;
			if (interestFree)
			{
				total = amount.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
				perInstallment = total.divide(BigDecimal.valueOf(n), MONEY_SCALE, RoundingMode.HALF_UP);
			}
			else
			{
				perInstallment = pmt(amount, rule.monthlyRate, n);
				total = perInstallment.multiply(BigDecimal.valueOf(n)).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
			}
			options.add(new MPInstallmentOption(n, perInstallment, total, interestFree, rule.monthlyRate));
		}
		LOG.debug("Computed {} installment option(s) for bin='{}' amount={} (rule={})",
				options.size(), mask(bin), amount, rule.ruleCode);
		return options;
	}

	@Override
	public int getMaxInstallments(final String bin, final BigDecimal amount, final String currency)
	{
		validateAmount(amount);
		final ResolvedRule rule = resolveRule(bin, amount, currency);
		return Math.max(1, Math.min(rule.maxInstallments,
				maxInstallmentsByMinAmount(amount, rule.minAmountPerInstallment)));
	}

	@Override
	public void validateInstallments(final String bin, final BigDecimal amount, final String currency,
			final int requestedInstallments)
	{
		if (requestedInstallments < 1)
		{
			throw new MercadoPagoException("Installment count must be >= 1, was " + requestedInstallments);
		}
		final int max = getMaxInstallments(bin, amount, currency);
		if (requestedInstallments > max)
		{
			throw new MercadoPagoException(String.format(
					"Requested %d installments but only %d allowed for bin '%s' and amount %s",
					requestedInstallments, max, mask(bin), amount));
		}
	}

	/** Standard fixed-payment amortization (Price table). */
	protected BigDecimal pmt(final BigDecimal principal, final BigDecimal monthlyRate, final int n)
	{
		final double pv = principal.doubleValue();
		final double i = monthlyRate.doubleValue();
		final double factor = 1.0d - Math.pow(1.0d + i, -n);
		final double pmt = factor == 0 ? pv / n : (pv * i) / factor;
		return BigDecimal.valueOf(pmt).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
	}

	protected int maxInstallmentsByMinAmount(final BigDecimal amount, final double minPerInstallment)
	{
		if (minPerInstallment <= 0)
		{
			return Integer.MAX_VALUE;
		}
		return Math.max(1, amount.divide(BigDecimal.valueOf(minPerInstallment), 0, RoundingMode.DOWN).intValue());
	}

	protected ResolvedRule resolveRule(final String bin, final BigDecimal amount, final String currency)
	{
		final List<MPInstallmentRuleModel> rules = installmentRuleDao.findMatchingRules(bin, currency);
		for (final MPInstallmentRuleModel r : rules)
		{
			final double minTotal = r.getMinTotalAmount() == null ? 0d : r.getMinTotalAmount().doubleValue();
			if (amount.doubleValue() >= minTotal)
			{
				return new ResolvedRule(
						StringUtils.defaultIfBlank(r.getCode(), "?"),
						r.getMaxInstallments() == null ? defaultMaxInstallments : r.getMaxInstallments(),
						r.getInterestFreeInstallments() == null ? defaultInterestFreeMax
								: r.getInterestFreeInstallments(),
						BigDecimal.valueOf(r.getMonthlyInterestRate() == null ? 0d : r.getMonthlyInterestRate()),
						r.getMinAmountPerInstallment() == null ? defaultMinAmountPerInstallment
								: r.getMinAmountPerInstallment());
			}
		}
		LOG.debug("No matching installment rule for bin='{}'; using engine defaults", mask(bin));
		return new ResolvedRule("DEFAULT", defaultMaxInstallments, defaultInterestFreeMax,
				BigDecimal.ZERO, defaultMinAmountPerInstallment);
	}

	private void validateAmount(final BigDecimal amount)
	{
		if (amount == null || amount.signum() <= 0)
		{
			throw new MercadoPagoException("Installment amount must be a positive value");
		}
	}

	private String mask(final String bin)
	{
		return StringUtils.isBlank(bin) ? "-" : StringUtils.left(bin, 6);
	}

	/** Immutable snapshot of the resolved rule values. */
	protected static final class ResolvedRule
	{
		final String ruleCode;
		final int maxInstallments;
		final int interestFreeInstallments;
		final BigDecimal monthlyRate;
		final double minAmountPerInstallment;

		ResolvedRule(final String ruleCode, final int maxInstallments, final int interestFreeInstallments,
				final BigDecimal monthlyRate, final double minAmountPerInstallment)
		{
			this.ruleCode = ruleCode;
			this.maxInstallments = maxInstallments;
			this.interestFreeInstallments = interestFreeInstallments;
			this.monthlyRate = monthlyRate;
			this.minAmountPerInstallment = minAmountPerInstallment;
		}
	}

	@Required
	public void setInstallmentRuleDao(final MPInstallmentRuleDao installmentRuleDao)
	{
		this.installmentRuleDao = installmentRuleDao;
	}

	public void setDefaultMaxInstallments(final int defaultMaxInstallments)
	{
		this.defaultMaxInstallments = defaultMaxInstallments;
	}

	public void setDefaultInterestFreeMax(final int defaultInterestFreeMax)
	{
		this.defaultInterestFreeMax = defaultInterestFreeMax;
	}

	public void setDefaultMinAmountPerInstallment(final double defaultMinAmountPerInstallment)
	{
		this.defaultMinAmountPerInstallment = defaultMinAmountPerInstallment;
	}
}
