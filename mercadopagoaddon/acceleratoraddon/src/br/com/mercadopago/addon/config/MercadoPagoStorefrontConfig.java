package br.com.mercadopago.addon.config;

/**
 * Simple holder exposing non-sensitive Mercado Pago storefront configuration
 * (the <b>public</b> key and locale) to the checkout view / JS. The access token
 * and webhook secret are never exposed here.
 */
public class MercadoPagoStorefrontConfig
{
	private String publicKey;
	private String locale = "pt-BR";

	public String getPublicKey()
	{
		return publicKey;
	}

	public void setPublicKey(final String publicKey)
	{
		this.publicKey = publicKey;
	}

	public String getLocale()
	{
		return locale;
	}

	public void setLocale(final String locale)
	{
		this.locale = locale;
	}
}
