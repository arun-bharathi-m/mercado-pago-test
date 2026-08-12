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
 * PIX (instant transfer) strategy. Creates a pending payment carrying the
 * QR code / copy-and-paste payload and an expiration used to size the stock
 * reservation TTL (default 30 minutes).
 */
public class MPPixStrategy extends AbstractMPPaymentStrategy
{
	private int pixExpirationMinutes = 30;

	@Override
	public String getSupportedMethod()
	{
		return "PIX";
	}

	@Override
	public MPPaymentResult authorize(final MPPaymentContext ctx)
	{
		final Instant expiry = Instant.now().plusSeconds(pixExpirationMinutes * 60L);

		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("transaction_amount", ctx.getAmount());
		body.put("description", "Order " + ctx.getOrderCode());
		body.put("payment_method_id", "pix");
		body.put("external_reference", ctx.getOrderCode());
		body.put("date_of_expiration", OffsetDateTime.ofInstant(expiry, ZoneOffset.UTC)
				.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
		body.put("payer", buildPayer(ctx));

		LOG.info("Creating PIX payment for order {} amount {} (expires in {} min)",
				ctx.getOrderCode(), ctx.getAmount(), pixExpirationMinutes);

		final Map<String, Object> response = getApiClient()
				.createPayment(body, "pix-" + ctx.getOrderCode());
		final MPPaymentResult result = mapResult(response);
		result.setExpiresAt(Date.from(expiry));
		return result;
	}

	public void setPixExpirationMinutes(final int pixExpirationMinutes)
	{
		this.pixExpirationMinutes = pixExpirationMinutes;
	}
}
