package br.com.mercadopago.core.client.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Required;

import com.fasterxml.jackson.databind.ObjectMapper;

import br.com.mercadopago.core.client.MercadoPagoApiClient;
import br.com.mercadopago.core.exception.MercadoPagoException;

/**
 * Default {@link MercadoPagoApiClient} backed by {@link HttpURLConnection}.
 * <p>
 * Deliberately dependency-light (no external HTTP client) so it drops into any
 * SAP Commerce classpath. Adds bearer auth, idempotency keys, a bounded retry
 * loop for transient 5xx/timeout failures and response sanitisation.
 */
public class DefaultMercadoPagoApiClient implements MercadoPagoApiClient
{
	private static final Logger LOG = LogManager.getLogger(DefaultMercadoPagoApiClient.class);
	private static final ObjectMapper MAPPER = new ObjectMapper();

	private String baseUrl;
	private String accessToken;
	private int connectTimeoutMs = 5000;
	private int readTimeoutMs = 15000;
	private int maxRetries = 2;
	private String integratorId;

	@Override
	public Map<String, Object> createPayment(final Map<String, Object> body, final String idempotencyKey)
	{
		final String key = StringUtils.defaultIfBlank(idempotencyKey, UUID.randomUUID().toString());
		return execute("POST", "/v1/payments", body, key);
	}

	@Override
	public Map<String, Object> getPayment(final String paymentId)
	{
		validateId(paymentId);
		return execute("GET", "/v1/payments/" + paymentId, null, null);
	}

	@Override
	public Map<String, Object> cancelPayment(final String paymentId, final String idempotencyKey)
	{
		validateId(paymentId);
		return execute("PUT", "/v1/payments/" + paymentId, Map.of("status", "cancelled"),
				StringUtils.defaultIfBlank(idempotencyKey, "cancel-" + paymentId));
	}

	@Override
	public Map<String, Object> refundPayment(final String paymentId, final String idempotencyKey)
	{
		validateId(paymentId);
		return execute("POST", "/v1/payments/" + paymentId + "/refunds", Map.of(),
				StringUtils.defaultIfBlank(idempotencyKey, "refund-" + paymentId));
	}

	private void validateId(final String id)
	{
		if (StringUtils.isBlank(id))
		{
			throw new MercadoPagoException("Mercado Pago payment id must not be blank");
		}
	}

	/**
	 * Executes an HTTP call with bounded retries. Only idempotent-safe transient
	 * failures (timeouts / HTTP 5xx) are retried; 4xx errors fail fast.
	 */
	@SuppressWarnings("unchecked")
	protected Map<String, Object> execute(final String method, final String path,
			final Map<String, Object> body, final String idempotencyKey)
	{
		final String url = StringUtils.stripEnd(baseUrl, "/") + path;
		MercadoPagoException lastError = null;

		for (int attempt = 0; attempt <= maxRetries; attempt++)
		{
			HttpURLConnection conn = null;
			try
			{
				conn = openConnection(url, method, idempotencyKey);

				if (body != null && !"GET".equals(method))
				{
					final byte[] payload = MAPPER.writeValueAsBytes(body);
					conn.setDoOutput(true);
					try (OutputStream os = conn.getOutputStream())
					{
						os.write(payload);
					}
				}

				final int status = conn.getResponseCode();
				final String responseBody = readBody(conn, status);

				if (status >= 200 && status < 300)
				{
					if (LOG.isDebugEnabled())
					{
						LOG.debug("MP {} {} -> {} ({} bytes)", method, path, status,
								responseBody == null ? 0 : responseBody.length());
					}
					return StringUtils.isBlank(responseBody)
							? Map.of()
							: MAPPER.readValue(responseBody, Map.class);
				}

				final boolean retryable = status >= 500;
				lastError = buildError(status, responseBody, retryable);
				LOG.warn("MP {} {} failed with HTTP {} (attempt {}/{}): {}", method, path, status,
						attempt + 1, maxRetries + 1, sanitize(responseBody));
				if (!retryable)
				{
					throw lastError;
				}
			}
			catch (final IOException ioe)
			{
				lastError = new MercadoPagoException(
						"I/O error calling Mercado Pago " + method + " " + path, ioe, -1, null, true);
				LOG.warn("MP {} {} I/O error (attempt {}/{}): {}", method, path, attempt + 1,
						maxRetries + 1, ioe.getMessage());
			}
			finally
			{
				if (conn != null)
				{
					conn.disconnect();
				}
			}

			backoff(attempt);
		}
		throw lastError != null ? lastError
				: new MercadoPagoException("Mercado Pago call failed: " + method + " " + path);
	}

	protected HttpURLConnection openConnection(final String url, final String method,
			final String idempotencyKey) throws IOException
	{
		final HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
		conn.setRequestMethod(method);
		conn.setConnectTimeout(connectTimeoutMs);
		conn.setReadTimeout(readTimeoutMs);
		conn.setRequestProperty("Authorization", "Bearer " + accessToken);
		conn.setRequestProperty("Content-Type", "application/json");
		conn.setRequestProperty("Accept", "application/json");
		if (StringUtils.isNotBlank(idempotencyKey))
		{
			conn.setRequestProperty("X-Idempotency-Key", idempotencyKey);
		}
		if (StringUtils.isNotBlank(integratorId))
		{
			conn.setRequestProperty("x-integrator-id", integratorId);
		}
		return conn;
	}

	private String readBody(final HttpURLConnection conn, final int status) throws IOException
	{
		final InputStream is = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
		if (is == null)
		{
			return null;
		}
		try (is)
		{
			return new String(is.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@SuppressWarnings("unchecked")
	private MercadoPagoException buildError(final int status, final String responseBody, final boolean retryable)
	{
		String apiCode = null;
		String message = "Mercado Pago API error (HTTP " + status + ")";
		try
		{
			if (StringUtils.isNotBlank(responseBody))
			{
				final Map<String, Object> parsed = MAPPER.readValue(responseBody, Map.class);
				apiCode = String.valueOf(parsed.getOrDefault("error", parsed.get("code")));
				if (parsed.get("message") != null)
				{
					message = message + ": " + parsed.get("message");
				}
			}
		}
		catch (final IOException ignore)
		{
			// non-JSON error body; keep generic message
		}
		return new MercadoPagoException(message, null, status, apiCode, retryable);
	}

	private void backoff(final int attempt)
	{
		try
		{
			Thread.sleep(Math.min(1000L * (attempt + 1), 3000L));
		}
		catch (final InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
	}

	/** Removes obvious sensitive tokens before logging. */
	private String sanitize(final String body)
	{
		if (body == null)
		{
			return "";
		}
		return body.replaceAll("(?i)(token\"\\s*:\\s*\")[^\"]+", "$1***");
	}

	@Required
	public void setBaseUrl(final String baseUrl)
	{
		this.baseUrl = baseUrl;
	}

	@Required
	public void setAccessToken(final String accessToken)
	{
		this.accessToken = accessToken;
	}

	public void setConnectTimeoutMs(final int connectTimeoutMs)
	{
		this.connectTimeoutMs = connectTimeoutMs;
	}

	public void setReadTimeoutMs(final int readTimeoutMs)
	{
		this.readTimeoutMs = readTimeoutMs;
	}

	public void setMaxRetries(final int maxRetries)
	{
		this.maxRetries = maxRetries;
	}

	public void setIntegratorId(final String integratorId)
	{
		this.integratorId = integratorId;
	}
}
