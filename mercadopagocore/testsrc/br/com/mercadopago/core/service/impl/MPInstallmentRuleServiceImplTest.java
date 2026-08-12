package br.com.mercadopago.core.service.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import de.hybris.bootstrap.annotations.UnitTest;

import br.com.mercadopago.core.dao.MPInstallmentRuleDao;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.model.MPInstallmentRuleModel;
import br.com.mercadopago.core.service.MPInstallmentOption;

/**
 * Unit tests for the installment engine ({@link MPInstallmentRuleServiceImpl}).
 *
 * <p>Covers the three behaviours that matter financially: the interest-free
 * straight-division path (engine defaults), the min-amount-per-installment cap,
 * the requested-installment validation, and the interest-bearing Price/PMT tier
 * driven by a matching rule.</p>
 */
@UnitTest
public class MPInstallmentRuleServiceImplTest
{
	@Mock
	private MPInstallmentRuleDao installmentRuleDao;

	private MPInstallmentRuleServiceImpl service;

	@Before
	public void setUp()
	{
		MockitoAnnotations.initMocks(this);
		service = new MPInstallmentRuleServiceImpl();
		service.setInstallmentRuleDao(installmentRuleDao);
		// Engine defaults: 12 max, 1 interest-free, min R$5/installment, 0% rate.
		service.setDefaultMaxInstallments(12);
		service.setDefaultInterestFreeMax(1);
		service.setDefaultMinAmountPerInstallment(5.0d);
	}

	@Test
	public void defaultsProduceInterestFreeStraightDivision()
	{
		// No rule matches -> engine defaults; default rate 0 makes ALL options interest-free.
		when(installmentRuleDao.findMatchingRules("411111", "BRL"))
				.thenReturn(Collections.<MPInstallmentRuleModel> emptyList());

		final List<MPInstallmentOption> options =
				service.getInstallmentOptions("411111", new BigDecimal("1000.00"), "BRL");

		assertEquals("R$1000 / R$5 min per installment is capped by max=12", 12, options.size());
		final MPInstallmentOption two = options.get(1); // 2x
		assertEquals(2, two.getInstallments());
		assertTrue("default rate 0 => interest free", two.isInterestFree());
		assertEquals(new BigDecimal("500.00"), two.getInstallmentAmount());
		assertEquals(new BigDecimal("1000.00"), two.getTotalAmount());
	}

	@Test
	public void minAmountPerInstallmentCapsTheCount()
	{
		when(installmentRuleDao.findMatchingRules(null, "BRL"))
				.thenReturn(Collections.<MPInstallmentRuleModel> emptyList());

		// R$30 total, R$5 min per installment -> at most 6 installments.
		final List<MPInstallmentOption> options =
				service.getInstallmentOptions(null, new BigDecimal("30.00"), "BRL");

		assertEquals(6, options.size());
		assertEquals(6, options.get(options.size() - 1).getInstallments());
	}

	@Test
	public void validateInstallmentsAcceptsWithinMaxAndRejectsAbove()
	{
		when(installmentRuleDao.findMatchingRules(null, "BRL"))
				.thenReturn(Collections.<MPInstallmentRuleModel> emptyList());

		// max for R$30 is 6 -> 6 accepted, 7 rejected.
		service.validateInstallments(null, new BigDecimal("30.00"), "BRL", 6);
		try
		{
			service.validateInstallments(null, new BigDecimal("30.00"), "BRL", 7);
			fail("Expected MercadoPagoException for 7 installments");
		}
		catch (final MercadoPagoException expected)
		{
			// ok
		}
	}

	@Test
	public void interestBearingTierUsesPmtBeyondInterestFreeCount()
	{
		final MPInstallmentRuleModel rule = org.mockito.Mockito.mock(MPInstallmentRuleModel.class);
		when(rule.getCode()).thenReturn("VISA-STD");
		when(rule.getMinTotalAmount()).thenReturn(Double.valueOf(0d));
		when(rule.getMaxInstallments()).thenReturn(Integer.valueOf(10));
		when(rule.getInterestFreeInstallments()).thenReturn(Integer.valueOf(3));
		when(rule.getMonthlyInterestRate()).thenReturn(Double.valueOf(0.02d));
		when(rule.getMinAmountPerInstallment()).thenReturn(Double.valueOf(5.0d));
		when(installmentRuleDao.findMatchingRules("411111", "BRL"))
				.thenReturn(Arrays.asList(rule));

		final List<MPInstallmentOption> options =
				service.getInstallmentOptions("411111", new BigDecimal("1000.00"), "BRL");

		assertEquals(10, options.size());
		// Within the interest-free tier (<=3) -> straight division, no interest.
		final MPInstallmentOption three = options.get(2);
		assertTrue(three.isInterestFree());
		assertEquals(new BigDecimal("1000.00"), three.getTotalAmount());
		// Beyond the tier (4x) -> interest applied, total exceeds principal.
		final MPInstallmentOption four = options.get(3);
		assertFalse(four.isInterestFree());
		assertTrue("interest-bearing total must exceed principal",
				four.getTotalAmount().compareTo(new BigDecimal("1000.00")) > 0);
	}
}
