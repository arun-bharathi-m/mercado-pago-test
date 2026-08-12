package br.com.mercadopago.core.strategy.impl;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Required;

import br.com.mercadopago.core.service.MPInstallmentRuleService;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Credit / debit card strategy (also reused for debit).
 * <p>
 * Consumes a one-time card token produced by MP.js v2 on the client — the raw
 * PAN never reaches SAP Commerce (PCI-DSS SAQ-A). The requested installment
 * count is validated against the BIN-based installment engine before the call.
 */
public class MPCreditCardStrategy extends AbstractMPPaymentStrategy
{
	private MPInstallmentRuleService installmentRuleService;

	@Override
	public String getSupportedMethod()
	{
		return "CREDIT_CARD";
	}

	@Override
	public MPPaymentResult authorize(final MPPaymentContext ctx)
	{
		requireToken(ctx.getCardToken(), "Card payment");
		final int installments = ctx.getInstallments() == null ? 1 : ctx.getInstallments().intValue();

		// Defensive server-side validation of the installment count against BIN rules.
		if (installmentRuleService != null)
		{
			installmentRuleService.validateInstallments(ctx.getCardBin(), ctx.getAmount(),
					ctx.getCurrency(), installments);
		}

		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("transaction_amount", ctx.getAmount());
		body.put("token", ctx.getCardToken());
		body.put("description", "Order " + ctx.getOrderCode());
		body.put("installments", Integer.valueOf(installments));
		body.put("external_reference", ctx.getOrderCode());
		body.put("capture", Boolean.TRUE);
		if (StringUtils.isNotBlank(ctx.getPaymentMethodId()))
		{
			body.put("payment_method_id", ctx.getPaymentMethodId());
		}
		if (StringUtils.isNotBlank(ctx.getIssuerId()))
		{
			body.put("issuer_id", ctx.getIssuerId());
		}
		body.put("payer", buildPayer(ctx));

		LOG.info("Creating card payment for order {} amount {} installments {} bin {}",
				ctx.getOrderCode(), ctx.getAmount(), installments, StringUtils.left(ctx.getCardBin(), 6));

		final Map<String, Object> response = getApiClient()
				.createPayment(body, "card-" + ctx.getOrderCode());
		return mapResult(response);
	}

	@Required
	public void setInstallmentRuleService(final MPInstallmentRuleService installmentRuleService)
	{
		this.installmentRuleService = installmentRuleService;
	}
}
