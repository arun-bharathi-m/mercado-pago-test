package br.com.mercadopago.facades.data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Client-facing installment option DTO used to render the installment selector.
 */
public class MPInstallmentData implements Serializable
{
	private static final long serialVersionUID = 1L;

	private int installments;
	private BigDecimal installmentAmount;
	private BigDecimal totalAmount;
	private boolean interestFree;
	private BigDecimal monthlyInterestRate;
	/** Pre-formatted label for direct display, e.g. "3x of R$ 33,33 interest-free". */
	private String label;

	public int getInstallments() { return installments; }
	public void setInstallments(final int v) { this.installments = v; }
	public BigDecimal getInstallmentAmount() { return installmentAmount; }
	public void setInstallmentAmount(final BigDecimal v) { this.installmentAmount = v; }
	public BigDecimal getTotalAmount() { return totalAmount; }
	public void setTotalAmount(final BigDecimal v) { this.totalAmount = v; }
	public boolean isInterestFree() { return interestFree; }
	public void setInterestFree(final boolean v) { this.interestFree = v; }
	public BigDecimal getMonthlyInterestRate() { return monthlyInterestRate; }
	public void setMonthlyInterestRate(final BigDecimal v) { this.monthlyInterestRate = v; }
	public String getLabel() { return label; }
	public void setLabel(final String v) { this.label = v; }
}
