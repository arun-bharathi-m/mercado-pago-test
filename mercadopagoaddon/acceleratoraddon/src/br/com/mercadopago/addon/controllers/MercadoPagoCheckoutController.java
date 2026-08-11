package br.com.mercadopago.addon.controllers;

import java.math.BigDecimal;
import java.util.List;

import javax.annotation.Resource;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import br.com.mercadopago.addon.config.MercadoPagoStorefrontConfig;
import br.com.mercadopago.facades.MPPaymentFacade;
import br.com.mercadopago.facades.data.MPInstallmentData;
import br.com.mercadopago.facades.data.MPPaymentRequestData;
import br.com.mercadopago.facades.data.MPPaymentResponseData;

/**
 * Storefront controller for the Mercado Pago transparent checkout.
 * <ul>
 *   <li>{@code GET  /checkout/multi/mercadopago/select} renders the payment form
 *       (which loads MP.js v2 with the public key).</li>
 *   <li>{@code GET  /checkout/multi/mercadopago/installments} returns installment
 *       options for a BIN as JSON (called live as the shopper types the card).</li>
 *   <li>{@code POST /checkout/multi/mercadopago/pay} accepts the tokenized payload
 *       and creates the payment.</li>
 * </ul>
 */
@Controller
@RequestMapping(value = "/checkout/multi/mercadopago")
public class MercadoPagoCheckoutController
{
	private static final Logger LOG = LogManager.getLogger(MercadoPagoCheckoutController.class);
	private static final String PAGE = "pages/checkout/mercadopagoPaymentPage";

	@Resource(name = "mpPaymentFacade")
	private MPPaymentFacade mpPaymentFacade;

	@Resource(name = "mercadoPagoStorefrontConfig")
	private MercadoPagoStorefrontConfig mercadoPagoStorefrontConfig;

	@GetMapping(value = "/select")
	public String select(final Model model)
	{
		model.addAttribute("mpPublicKey", mercadoPagoStorefrontConfig.getPublicKey());
		model.addAttribute("mpLocale", mercadoPagoStorefrontConfig.getLocale());
		return PAGE;
	}

	@GetMapping(value = "/installments", produces = MediaType.APPLICATION_JSON_VALUE)
	@ResponseBody
	public List<MPInstallmentData> installments(
			@RequestParam("bin") final String bin,
			@RequestParam("amount") final BigDecimal amount,
			@RequestParam(value = "currency", required = false) final String currency)
	{
		LOG.debug("Installment lookup bin={} amount={}", StringUtils.left(bin, 6), amount);
		return mpPaymentFacade.getInstallmentOptions(bin, amount, currency);
	}

	@PostMapping(value = "/pay", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@ResponseBody
	public MPPaymentResponseData pay(@RequestBody final MPPaymentRequestData request)
	{
		LOG.info("Storefront pay request method={} order={}", request.getPaymentMethod(),
				request.getOrderCode());
		return mpPaymentFacade.createPayment(request);
	}
}
