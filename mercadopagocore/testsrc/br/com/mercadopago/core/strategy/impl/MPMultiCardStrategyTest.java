package br.com.mercadopago.core.strategy.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Matchers.anyMap;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import de.hybris.bootstrap.annotations.UnitTest;

import br.com.mercadopago.core.client.MercadoPagoApiClient;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentContext.CardLeg;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Unit tests for the multi-card orchestration saga ({@link MPMultiCardStrategy}).
 *
 * <p>Verifies the happy path (both legs approved, no compensation) and the
 * compensating-transaction path (a rejected second leg must void the first
 * already-authorized leg and fail the whole payment), plus leg validation.</p>
 */
@UnitTest
public class MPMultiCardStrategyTest
{
	@Mock
	private MercadoPagoApiClient apiClient;

	private MPMultiCardStrategy strategy;

	@Before
	public void setUp()
	{
		MockitoAnnotations.initMocks(this);
		strategy = new MPMultiCardStrategy();
		strategy.setApiClient(apiClient);
		strategy.setMaxCards(2);
	}

	private static MPPaymentContext ctxWithTwoLegs(final String a, final String b)
	{
		final MPPaymentContext ctx = new MPPaymentContext();
		ctx.setOrderCode("ORDER-1");
		ctx.setAmount(new BigDecimal("100.00"));
		ctx.setPayerEmail("shopper@example.com");

		final CardLeg leg1 = new CardLeg();
		leg1.setCardToken("tok-1");
		leg1.setAmount(new BigDecimal(a));
		ctx.getCardLegs().add(leg1);

		final CardLeg leg2 = new CardLeg();
		leg2.setCardToken("tok-2");
		leg2.setAmount(new BigDecimal(b));
		ctx.getCardLegs().add(leg2);
		return ctx;
	}

	private static Map<String, Object> approved(final String id)
	{
		final Map<String, Object> m = new HashMap<>();
		m.put("id", id);
		m.put("status", "approved");
		return m;
	}

	private static Map<String, Object> rejected(final String id)
	{
		final Map<String, Object> m = new HashMap<>();
		m.put("id", id);
		m.put("status", "rejected");
		m.put("status_detail", "cc_rejected_insufficient_amount");
		return m;
	}

	@Test
	public void bothLegsApprovedAggregatesAndNeverCompensates()
	{
		when(apiClient.createPayment(anyMap(), eq("multicard-ORDER-1-leg1"))).thenReturn(approved("p1"));
		when(apiClient.createPayment(anyMap(), eq("multicard-ORDER-1-leg2"))).thenReturn(approved("p2"));

		final MPPaymentResult result = strategy.authorize(ctxWithTwoLegs("60.00", "40.00"));

		assertTrue(result.isApproved());
		assertEquals(2, result.getLegPaymentIds().size());
		assertEquals("p1", result.getLegPaymentIds().get(0));
		assertEquals("p2", result.getLegPaymentIds().get(1));
		// No leg failed -> compensation (cancelPayment) must never run.
		verify(apiClient, never()).cancelPayment(anyString(), anyString());
	}

	@Test
	public void rejectedSecondLegVoidsFirstLegAndFails()
	{
		when(apiClient.createPayment(anyMap(), eq("multicard-ORDER-1-leg1"))).thenReturn(approved("p1"));
		when(apiClient.createPayment(anyMap(), eq("multicard-ORDER-1-leg2"))).thenReturn(rejected("p2"));

		try
		{
			strategy.authorize(ctxWithTwoLegs("60.00", "40.00"));
			fail("Expected MercadoPagoException when second leg is rejected");
		}
		catch (final MercadoPagoException expected)
		{
			// Compensation must void the first (already authorized) leg exactly once.
			verify(apiClient, times(1)).cancelPayment(eq("p1"), eq("compensate-p1"));
			// The rejected leg was never authorized, so it is not compensated.
			verify(apiClient, never()).cancelPayment(eq("p2"), anyString());
		}
	}

	@Test
	public void legSumMustEqualOrderTotal()
	{
		try
		{
			// 60 + 30 = 90 != 100 order total.
			strategy.authorize(ctxWithTwoLegs("60.00", "30.00"));
			fail("Expected MercadoPagoException for mismatched leg sum");
		}
		catch (final MercadoPagoException expected)
		{
			// ok
		}
		verify(apiClient, never()).createPayment(anyMap(), anyString());
	}

	@Test
	public void atLeastTwoLegsRequired()
	{
		final MPPaymentContext ctx = new MPPaymentContext();
		ctx.setOrderCode("ORDER-2");
		ctx.setAmount(new BigDecimal("50.00"));
		final CardLeg only = new CardLeg();
		only.setCardToken("tok-1");
		only.setAmount(new BigDecimal("50.00"));
		ctx.getCardLegs().add(only);

		try
		{
			strategy.authorize(ctx);
			fail("Expected MercadoPagoException for a single leg");
		}
		catch (final MercadoPagoException expected)
		{
			// ok
		}
	}
}
