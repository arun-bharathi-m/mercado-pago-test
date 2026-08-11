package br.com.mercadopago.core.strategy.impl;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Boleto Bancário strategy. Creates a pending payment returning the printable
 * boleto URL and barcode; stock is reserved until the boleto expiration
 * (default 3 days) as required for Brazilian offline payment.
 */
public class MPBoletoStrategy extends AbstractMPPaymentStrategy
{
	private int boletoExpirationDays = 3;

	@Override
	public String getSupportedMethod()
	{
		return "BOLETO";
	}

	@Override
	public MPPaymentResult authorize(final MPPaymentContext ctx)
	{
		final Instant expiry = Instant.now().plusSeconds(boletoExpirationDays * 24L * 60L * 60L);

		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("transaction_amount", ctx.getAmount());
		body.put("description", "Order " + ctx.getOrderCode());
		body.put("payment_method_id", "bolbradesco");
		body.put("external_reference", ctx.getOrderCode());
		body.put("date_of_expiration", OffsetDateTime.ofInstant(expiry, ZoneOffset.UTC)
				.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
		body.put("payer", buildPayer(ctx));

		LOG.info("Creating boleto payment for order {} amount {} (expires in {} day(s))",
				ctx.getOrderCode(), ctx.getAmount(), boletoExpirationDays);

		final Map<String, Object> response = getApiClient()
				.createPayment(body, "boleto-" + ctx.getOrderCode());
		final MPPaymentResult result = mapResult(response);
		result.setExpiresAt(Date.from(expiry));
		return result;
	}

	public void setBoletoExpirationDays(final int boletoExpirationDays)
	{
		this.boletoExpirationDays = boletoExpirationDays;
	}
}
