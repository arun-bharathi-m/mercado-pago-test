package br.com.mercadopago.core.exception;

/**
 * Base runtime exception for all Mercado Pago integration failures.
 * Carries the HTTP status and the (sanitized) API error body when available.
 */
public class MercadoPagoException extends RuntimeException
{
	private final int httpStatus;
	private final String apiErrorCode;
	private final boolean retryable;

	public MercadoPagoException(final String message)
	{
		this(message, null, -1, null, false);
	}

	public MercadoPagoException(final String message, final Throwable cause)
	{
		this(message, cause, -1, null, false);
	}

	public MercadoPagoException(final String message, final Throwable cause, final int httpStatus,
			final String apiErrorCode, final boolean retryable)
	{
		super(message, cause);
		this.httpStatus = httpStatus;
		this.apiErrorCode = apiErrorCode;
		this.retryable = retryable;
	}

	public int getHttpStatus()
	{
		return httpStatus;
	}

	public String getApiErrorCode()
	{
		return apiErrorCode;
	}

	/**
	 * @return {@code true} when the failure is transient (5xx / timeout) and the caller may retry.
	 */
	public boolean isRetryable()
	{
		return retryable;
	}
}
