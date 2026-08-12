package br.com.mercadopago.core.strategy;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Result returned by a {@link MPPaymentStrategy}. Carries the resolved status and
 * any method-specific artifacts (PIX QR, boleto url, per-leg ids for multi-card).
 */
public class MPPaymentResult implements Serializable
{
        private static final long serialVersionUID = 1L;

        private String paymentId;
        private String status;
        private String statusDetail;
        private boolean approved;
        private boolean pending;

        private String pixQrCode;
        private String pixQrCodeBase64;
        private String boletoUrl;
        private String boletoBarcode;
        private Date expiresAt;

        private final List<String> legPaymentIds = new ArrayList<>();
        private String rawResponse;
        private String redirectUrl;

        public String getPaymentId() { return paymentId; }
        public void setPaymentId(final String v) { this.paymentId = v; }
        public String getStatus() { return status; }
        public void setStatus(final String v) { this.status = v; }
        public String getStatusDetail() { return statusDetail; }
        public void setStatusDetail(final String v) { this.statusDetail = v; }
        public boolean isApproved() { return approved; }
        public void setApproved(final boolean v) { this.approved = v; }
        public boolean isPending() { return pending; }
        public void setPending(final boolean v) { this.pending = v; }
        public String getPixQrCode() { return pixQrCode; }
        public void setPixQrCode(final String v) { this.pixQrCode = v; }
        public String getPixQrCodeBase64() { return pixQrCodeBase64; }
        public void setPixQrCodeBase64(final String v) { this.pixQrCodeBase64 = v; }
        public String getBoletoUrl() { return boletoUrl; }
        public void setBoletoUrl(final String v) { this.boletoUrl = v; }
        public String getBoletoBarcode() { return boletoBarcode; }
        public void setBoletoBarcode(final String v) { this.boletoBarcode = v; }
        public Date getExpiresAt() { return expiresAt == null ? null : new Date(expiresAt.getTime()); }
        public void setExpiresAt(final Date v) { this.expiresAt = v == null ? null : new Date(v.getTime()); }
        public List<String> getLegPaymentIds() { return legPaymentIds; }
        public String getRawResponse() { return rawResponse; }
        public void setRawResponse(final String v) { this.rawResponse = v; }
        public String getRedirectUrl() { return redirectUrl; }
        public void setRedirectUrl(final String v) { this.redirectUrl = v; }
}
