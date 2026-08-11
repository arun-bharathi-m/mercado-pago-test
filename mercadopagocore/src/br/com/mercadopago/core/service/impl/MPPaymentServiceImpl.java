package br.com.mercadopago.core.service.impl;

import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Required;

import de.hybris.platform.servicelayer.model.ModelService;

import br.com.mercadopago.core.client.MercadoPagoApiClient;
import br.com.mercadopago.core.exception.MercadoPagoException;
import br.com.mercadopago.core.service.MPPaymentService;
import br.com.mercadopago.core.strategy.MPPaymentContext;
import br.com.mercadopago.core.strategy.MPPaymentResult;
import br.com.mercadopago.core.strategy.MPPaymentStrategy;

/**
 * Default {@link MPPaymentService}. Resolves the strategy for the requested
 * method from an injected registry and delegates. Keeps the service thin so new
 * payment methods are added purely by registering a new strategy bean.
 */
public class MPPaymentServiceImpl implements MPPaymentService
{
	private static final Logger LOG = LogManager.getLogger(MPPaymentServiceImpl.class);

	private Map<String, MPPaymentStrategy> strategyMap;
	private ModelService modelService;
	private MercadoPagoApiClient apiClient;

	@Override
	public MPPaymentResult createPayment(final String method, final MPPaymentContext context)
	{
		if (StringUtils.isBlank(method))
		{
			throw new MercadoPagoException("Payment method must not be blank");
		}
		if (context == null || context.getAmount() == null || context.getAmount().signum() <= 0)
		{
			throw new MercadoPagoException("Payment context requires a positive amount");
		}

		final MPPaymentStrategy strategy = strategyMap.get(method.toUpperCase());
		if (strategy == null)
		{
			throw new MercadoPagoException("Unsupported Mercado Pago payment method: " + method);
		}

		LOG.info("Dispatching payment for order {} to strategy {} ({})",
				context.getOrderCode(), strategy.getClass().getSimpleName(), method);
		try
		{
			final MPPaymentResult result = strategy.authorize(context);
			LOG.info("Payment for order {} resolved: id={} status={} approved={} pending={}",
					context.getOrderCode(), result.getPaymentId(), result.getStatus(),
					result.isApproved(), result.isPending());
			return result;
		}
		catch (final MercadoPagoException mpe)
		{
			LOG.error("Payment for order {} failed via {}: {}",
					context.getOrderCode(), method, mpe.getMessage());
			throw mpe;
		}
	}

	@Override
	public MPPaymentResult getPaymentStatus(final String paymentId)
	{
		if (StringUtils.isBlank(paymentId))
		{
			throw new MercadoPagoException("paymentId must not be blank");
		}
		final Map<String, Object> response = apiClient.getPayment(paymentId);
		final MPPaymentResult result = new MPPaymentResult();
		result.setPaymentId(String.valueOf(response.get("id")));
		final String status = String.valueOf(response.get("status"));
		result.setStatus(status);
		result.setStatusDetail(String.valueOf(response.get("status_detail")));
		result.setApproved("approved".equalsIgnoreCase(status) || "authorized".equalsIgnoreCase(status));
		result.setPending("pending".equalsIgnoreCase(status) || "in_process".equalsIgnoreCase(status));
		return result;
	}

	@Override
	public MPPaymentResult refund(final String paymentId)
	{
		if (StringUtils.isBlank(paymentId))
		{
			throw new MercadoPagoException("paymentId must not be blank");
		}
		LOG.info("Refunding Mercado Pago payment {}", paymentId);
		final Map<String, Object> response = apiClient.refundPayment(paymentId, "refund-" + paymentId);
		final MPPaymentResult result = new MPPaymentResult();
		result.setPaymentId(paymentId);
		result.setStatus("refunded");
		result.setRawResponse(String.valueOf(response));
		return result;
	}

	@Required
	public void setStrategyMap(final Map<String, MPPaymentStrategy> strategyMap)
	{
		this.strategyMap = strategyMap;
	}

	@Required
	public void setModelService(final ModelService modelService)
	{
		this.modelService = modelService;
	}

	@Required
	public void setApiClient(final MercadoPagoApiClient apiClient)
	{
		this.apiClient = apiClient;
	}
}
