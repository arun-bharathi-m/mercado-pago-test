package br.com.mercadopago.core.strategy.impl;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Mercado Pago Wallet strategy ("account_money" / saldo em conta).
 *
 * <p>Charges the shopper's Mercado Pago account balance via the Checkout API
 * ({@code POST /v1/payments} with {@code payment_method_id=account_money}). The
 * shopper must be the holder of the Mercado Pago account identified by the payer
 * email. Depending on the account configuration the payment may be approved
 * synchronously or return a redirect/authentication URL
 * ({@code init_point} / {@code ticket_url}) which the storefront forwards the
 * shopper to; final confirmation always arrives asynchronously via webhook.</p>
 */
public class MPWalletStrategy extends AbstractMPPaymentStrategy
{
	private String walletPaymentMethodId = "account_money";

	@Override
	public String getSupportedMethod()
	{
		return "WALLET";
	}

	@Override
	public MPPaymentResult authorize(final MPPaymentContext ctx)
	{
		if (StringUtils.isBlank(ctx.getPayerEmail()))
		{
			throw new MercadoPagoException(
					"Wallet payment requires the payer email of the Mercado Pago account");
		}

		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("transaction_amount", ctx.getAmount());
		body.put("description", "Order " + ctx.getOrderCode());
		body.put("payment_method_id",
				StringUtils.defaultIfBlank(ctx.getPaymentMethodId(), walletPaymentMethodId));
		body.put("external_reference", ctx.getOrderCode());
		body.put("capture", Boolean.TRUE);
		body.put("payer", buildPayer(ctx));

		LOG.info("Creating wallet (account_money) payment for order {} amount {}",
				ctx.getOrderCode(), ctx.getAmount());

		final Map<String, Object> response = getApiClient()
				.createPayment(body, "wallet-" + ctx.getOrderCode());
		final MPPaymentResult result = mapResult(response);
		result.setRedirectUrl(extractRedirectUrl(response));
		return result;
	}

	@SuppressWarnings("unchecked")
	protected String extractRedirectUrl(final Map<String, Object> response)
	{
		if (response == null)
		{
			return null;
		}
		final Object initPoint = response.get("init_point");
		if (initPoint != null)
		{
			return String.valueOf(initPoint);
		}
		final Object poi = response.get("point_of_interaction");
		if (poi instanceof Map)
		{
			final Object txData = ((Map<String, Object>) poi).get("transaction_data");
			if (txData instanceof Map)
			{
				final Object ticket = ((Map<String, Object>) txData).get("ticket_url");
				return ticket == null ? null : String.valueOf(ticket);
			}
		}
		return null;
	}

	public void setWalletPaymentMethodId(final String walletPaymentMethodId)
	{
		this.walletPaymentMethodId = walletPaymentMethodId;
	}
}
