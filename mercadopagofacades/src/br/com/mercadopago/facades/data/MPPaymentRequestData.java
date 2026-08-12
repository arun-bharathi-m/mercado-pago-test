package br.com.mercadopago.facades.data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-facing payment request DTO. Populated from the storefront checkout form
 * after MP.js v2 has tokenized any card data. Never carries a raw PAN/CVV.
 */
public class MPPaymentRequestData implements Serializable
{
	private static final long serialVersionUID = 1L;

	private String orderCode;
	private String paymentMethod;
	private BigDecimal amount;
	private String currency = "BRL";

	private String payerEmail;
	private String payerDocumentType;
	private String payerDocumentNumber;

	// single-card / token methods
	private String cardToken;
	private String cardBin;
	private Integer installments;
	private String issuerId;
	private String paymentMethodId;

	// multi-card legs
	private List<MPCardLegData> cardLegs = new ArrayList<>();

	/** Per-card leg payload for a multi-card split payment. */
	public static class MPCardLegData implements Serializable
	{
		private static final long serialVersionUID = 1L;
		private String cardToken;
		private String cardBin;
		private BigDecimal amount;
		private Integer installments;
		private String issuerId;
		private String paymentMethodId;

		public String getCardToken() { return cardToken; }
		public void setCardToken(final String v) { this.cardToken = v; }
		public String getCardBin() { return cardBin; }
		public void setCardBin(final String v) { this.cardBin = v; }
		public BigDecimal getAmount() { return amount; }
		public void setAmount(final BigDecimal v) { this.amount = v; }
		public Integer getInstallments() { return installments; }
		public void setInstallments(final Integer v) { this.installments = v; }
		public String getIssuerId() { return issuerId; }
		public void setIssuerId(final String v) { this.issuerId = v; }
		public String getPaymentMethodId() { return paymentMethodId; }
		public void setPaymentMethodId(final String v) { this.paymentMethodId = v; }
	}

	public String getOrderCode() { return orderCode; }
	public void setOrderCode(final String v) { this.orderCode = v; }
	public String getPaymentMethod() { return paymentMethod; }
	public void setPaymentMethod(final String v) { this.paymentMethod = v; }
	public BigDecimal getAmount() { return amount; }
	public void setAmount(final BigDecimal v) { this.amount = v; }
	public String getCurrency() { return currency; }
	public void setCurrency(final String v) { this.currency = v; }
	public String getPayerEmail() { return payerEmail; }
	public void setPayerEmail(final String v) { this.payerEmail = v; }
	public String getPayerDocumentType() { return payerDocumentType; }
	public void setPayerDocumentType(final String v) { this.payerDocumentType = v; }
	public String getPayerDocumentNumber() { return payerDocumentNumber; }
	public void setPayerDocumentNumber(final String v) { this.payerDocumentNumber = v; }
	public String getCardToken() { return cardToken; }
	public void setCardToken(final String v) { this.cardToken = v; }
	public String getCardBin() { return cardBin; }
	public void setCardBin(final String v) { this.cardBin = v; }
	public Integer getInstallments() { return installments; }
	public void setInstallments(final Integer v) { this.installments = v; }
	public String getIssuerId() { return issuerId; }
	public void setIssuerId(final String v) { this.issuerId = v; }
	public String getPaymentMethodId() { return paymentMethodId; }
	public void setPaymentMethodId(final String v) { this.paymentMethodId = v; }
	public List<MPCardLegData> getCardLegs() { return cardLegs; }
	public void setCardLegs(final List<MPCardLegData> v) { this.cardLegs = v; }
}
