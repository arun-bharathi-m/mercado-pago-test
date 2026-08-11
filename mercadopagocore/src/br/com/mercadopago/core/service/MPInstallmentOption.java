package br.com.mercadopago.core.service;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Immutable value object describing a single installment offer computed by the
 * {@link MPInstallmentRuleService}. This is a core-layer VO; the facade layer
 * maps it to a client-facing DTO.
 */
public class MPInstallmentOption implements Serializable
{
	private static final long serialVersionUID = 1L;

	private final int installments;
	private final BigDecimal installmentAmount;
	private final BigDecimal totalAmount;
	private final boolean interestFree;
	private final BigDecimal monthlyInterestRate;

	public MPInstallmentOption(final int installments, final BigDecimal installmentAmount,
			final BigDecimal totalAmount, final boolean interestFree, final BigDecimal monthlyInterestRate)
	{
		this.installments = installments;
		this.installmentAmount = installmentAmount;
		this.totalAmount = totalAmount;
		this.interestFree = interestFree;
		this.monthlyInterestRate = monthlyInterestRate;
	}

	public int getInstallments()
	{
		return installments;
	}

	public BigDecimal getInstallmentAmount()
	{
		return installmentAmount;
	}

	public BigDecimal getTotalAmount()
	{
		return totalAmount;
	}

	public boolean isInterestFree()
	{
		return interestFree;
	}

	public BigDecimal getMonthlyInterestRate()
	{
		return monthlyInterestRate;
	}

	@Override
	public String toString()
	{
		return String.format("%dx of %s%s (total %s)", installments, installmentAmount,
				interestFree ? " interest-free" : "", totalAmount);
	}
}
