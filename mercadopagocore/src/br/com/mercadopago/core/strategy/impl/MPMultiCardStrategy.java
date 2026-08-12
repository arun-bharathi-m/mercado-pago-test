package br.com.mercadopago.core.strategy.impl;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentContext.CardLeg;
import br.com.mercadopago.core.strategy.MPPaymentResult;

/**
 * Multi-card (2-card split) strategy implemented as an orchestration <b>saga</b>.
 *
 * <p>Mercado Pago has no native "charge two cards atomically" endpoint, so the
 * total is split across independent {@code POST /v1/payments} calls (legs). The
 * saga guarantees all-or-nothing semantics:</p>
 * <ol>
 *   <li>Authorize each leg sequentially, recording successfully authorized ids.</li>
 *   <li>If any leg is rejected or errors, run the <b>compensating action</b> —
 *       void/cancel every previously authorized leg — and fail the whole payment.</li>
 *   <li>Only when every leg is approved is the multi-card payment considered
 *       approved.</li>
 * </ol>
 *
 * <p>Compensation is best-effort and fully logged; a leg that cannot be voided
 * automatically is surfaced for manual reconciliation rather than silently
 * swallowed.</p>
 */
public class MPMultiCardStrategy extends AbstractMPPaymentStrategy
{
	private int maxCards = 2;
	private int legTimeoutMs = 20000;

	@Override
	public String getSupportedMethod()
	{
		return "MULTI_CARD";
	}

	@Override
	public MPPaymentResult authorize(final MPPaymentContext ctx)
	{
		final List<CardLeg> legs = ctx.getCardLegs();
		validateLegs(ctx, legs);

		final List<String> authorizedLegIds = new ArrayList<>();
		final MPPaymentResult aggregate = new MPPaymentResult();

		try
		{
			for (int i = 0; i < legs.size(); i++)
			{
				final CardLeg leg = legs.get(i);
				LOG.info("[multicard order={}] authorizing leg {}/{} amount {}",
						ctx.getOrderCode(), i + 1, legs.size(), leg.getAmount());

				final MPPaymentResult legResult = authorizeLeg(ctx, leg, i + 1);

				if (!legResult.isApproved())
				{
					throw new MercadoPagoException(String.format(
							"Multi-card leg %d not approved (status=%s, detail=%s) for order %s",
							i + 1, legResult.getStatus(), legResult.getStatusDetail(), ctx.getOrderCode()));
				}
				authorizedLegIds.add(legResult.getPaymentId());
				aggregate.getLegPaymentIds().add(legResult.getPaymentId());
			}

			// All legs approved -> aggregate success.
			aggregate.setApproved(true);
			aggregate.setPending(false);
			aggregate.setStatus("approved");
			aggregate.setPaymentId(String.join(",", authorizedLegIds));
			LOG.info("[multicard order={}] all {} legs approved: {}",
					ctx.getOrderCode(), legs.size(), authorizedLegIds);
			return aggregate;
		}
		catch (final RuntimeException failure)
		{
			LOG.error("[multicard order={}] failure after {} approved leg(s); starting compensation: {}",
					ctx.getOrderCode(), authorizedLegIds.size(), failure.getMessage());
			compensate(ctx.getOrderCode(), authorizedLegIds);
			if (failure instanceof MercadoPagoException)
			{
				throw failure;
			}
			throw new MercadoPagoException(
					"Multi-card payment failed for order " + ctx.getOrderCode(), failure);
		}
	}

	/** Authorizes a single card leg with capture. */
	protected MPPaymentResult authorizeLeg(final MPPaymentContext ctx, final CardLeg leg, final int index)
	{
		requireToken(leg.getCardToken(), "Multi-card leg " + index);
		if (leg.getAmount() == null || leg.getAmount().signum() <= 0)
		{
			throw new MercadoPagoException("Multi-card leg " + index + " amount must be positive");
		}

		final Map<String, Object> body = new LinkedHashMap<>();
		body.put("transaction_amount", leg.getAmount());
		body.put("token", leg.getCardToken());
		body.put("description", "Order " + ctx.getOrderCode() + " (leg " + index + ")");
		body.put("installments", leg.getInstallments() == null ? Integer.valueOf(1) : leg.getInstallments());
		body.put("external_reference", ctx.getOrderCode() + "-leg" + index);
		body.put("capture", Boolean.TRUE);
		if (StringUtils.isNotBlank(leg.getPaymentMethodId()))
		{
			body.put("payment_method_id", leg.getPaymentMethodId());
		}
		if (StringUtils.isNotBlank(leg.getIssuerId()))
		{
			body.put("issuer_id", leg.getIssuerId());
		}
		body.put("payer", buildPayer(ctx));

		// Deterministic idempotency key per leg so a retry never double-charges.
		final String idem = "multicard-" + ctx.getOrderCode() + "-leg" + index;
		final Map<String, Object> response = getApiClient().createPayment(body, idem);
		return mapResult(response);
	}

	/**
	 * Compensating transaction: void every already-authorized leg. Best effort —
	 * each failure is logged so it can be reconciled, but one failed void does not
	 * stop the others.
	 */
	protected void compensate(final String orderCode, final List<String> authorizedLegIds)
	{
		if (authorizedLegIds.isEmpty())
		{
			LOG.info("[multicard order={}] nothing to compensate", orderCode);
			return;
		}
		for (final String legId : authorizedLegIds)
		{
			try
			{
				LOG.warn("[multicard order={}] compensating (cancelling) leg payment {}", orderCode, legId);
				getApiClient().cancelPayment(legId, "compensate-" + legId);
			}
			catch (final RuntimeException ex)
			{
				// Do not abort the rest of compensation; flag for manual reconciliation.
				LOG.error("[multicard order={}] COMPENSATION FAILED for leg {} - MANUAL RECONCILIATION "
						+ "REQUIRED: {}", orderCode, legId, ex.getMessage(), ex);
			}
		}
	}

	protected void validateLegs(final MPPaymentContext ctx, final List<CardLeg> legs)
	{
		if (legs == null || legs.size() < 2)
		{
			throw new MercadoPagoException("Multi-card payment requires at least 2 card legs");
		}
		if (legs.size() > maxCards)
		{
			throw new MercadoPagoException("Multi-card payment supports at most " + maxCards + " cards");
		}
		BigDecimal sum = BigDecimal.ZERO;
		for (final CardLeg leg : legs)
		{
			if (leg.getAmount() == null || leg.getAmount().signum() <= 0)
			{
				throw new MercadoPagoException("Each multi-card leg must have a positive amount");
			}
			sum = sum.add(leg.getAmount());
		}
		if (ctx.getAmount() != null && sum.compareTo(ctx.getAmount()) != 0)
		{
			throw new MercadoPagoException(String.format(
					"Sum of card legs (%s) does not equal order total (%s)", sum, ctx.getAmount()));
		}
	}

	public void setMaxCards(final int maxCards)
	{
		this.maxCards = maxCards;
	}

	public void setLegTimeoutMs(final int legTimeoutMs)
	{
		this.legTimeoutMs = legTimeoutMs;
	}
}
