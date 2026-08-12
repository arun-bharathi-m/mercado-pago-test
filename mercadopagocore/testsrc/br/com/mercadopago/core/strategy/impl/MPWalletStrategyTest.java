package br.com.mercadopago.core.strategy.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Matchers.anyMap;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import de.hybris.bootstrap.annotations.UnitTest;

import br.com.mercadopago.core.client.MercadoPagoApiClient;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Unit tests for the Wallet (account_money) strategy ({@link MPWalletStrategy}).
 *
 * <p>Verifies the request body ({@code payment_method_id=account_money},
 * external_reference), the deterministic idempotency key, extraction of the
 * redirect URL, and the payer-email precondition.</p>
 */
@UnitTest
public class MPWalletStrategyTest
{
	@Mock
	private MercadoPagoApiClient apiClient;

	private MPWalletStrategy strategy;

	@Before
	public void setUp()
	{
		MockitoAnnotations.initMocks(this);
		strategy = new MPWalletStrategy();
		strategy.setApiClient(apiClient);
		strategy.setWalletPaymentMethodId("account_money");
	}

	private static MPPaymentContext ctx()
	{
		final MPPaymentContext ctx = new MPPaymentContext();
		ctx.setOrderCode("ORDER-1");
		ctx.setAmount(new BigDecimal("75.00"));
		ctx.setPayerEmail("shopper@example.com");
		return ctx;
	}

	@Test
	public void buildsAccountMoneyBodyWithIdempotencyKeyAndRedirectUrl()
	{
		final Map<String, Object> response = new HashMap<>();
		response.put("id", "pay-99");
		response.put("status", "pending");
		response.put("init_point", "https://www.mercadopago.com.br/checkout/redirect/abc");
		when(apiClient.createPayment(anyMap(), eq("wallet-ORDER-1"))).thenReturn(response);

		final MPPaymentResult result = strategy.authorize(ctx());

		final ArgumentCaptor<Map> bodyCaptor = ArgumentCaptor.forClass(Map.class);
		verify(apiClient).createPayment(bodyCaptor.capture(), eq("wallet-ORDER-1"));
		final Map<String, Object> body = bodyCaptor.getValue();

		assertEquals("account_money", body.get("payment_method_id"));
		assertEquals("ORDER-1", body.get("external_reference"));
		assertEquals(new BigDecimal("75.00"), body.get("transaction_amount"));
		assertTrue("payer block must be present", body.containsKey("payer"));

		assertEquals("pay-99", result.getPaymentId());
		assertEquals("https://www.mercadopago.com.br/checkout/redirect/abc", result.getRedirectUrl());
	}

	@Test
	public void requiresPayerEmail()
	{
		final MPPaymentContext ctx = ctx();
		ctx.setPayerEmail(null);
		try
		{
			strategy.authorize(ctx);
			fail("Expected MercadoPagoException when payer email is missing");
		}
		catch (final MercadoPagoException expected)
		{
			// ok
		}
	}
}
