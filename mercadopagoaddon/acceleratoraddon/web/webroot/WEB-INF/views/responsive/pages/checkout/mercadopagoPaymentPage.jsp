<%@ page trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="spring" uri="http://www.springframework.org/tags" %>
<%@ taglib prefix="template" tagdir="/WEB-INF/tags/responsive/template" %>
<%--
  Mercado Pago transparent-checkout payment page.
  Card data is tokenized in the browser by MP.js v2 (Secure Fields) and NEVER
  submitted to SAP Commerce, keeping the merchant in PCI-DSS SAQ-A scope.
--%>
<template:page pageTitle="${pageTitle}">

    <%-- Official Mercado Pago SDK v2 --%>
    <script src="https://sdk.mercadopago.com/js/v2"></script>

    <div class="mp-checkout" id="mp-checkout"
         data-public-key="${fn:escapeXml(mpPublicKey)}"
         data-locale="${fn:escapeXml(mpLocale)}"
         data-amount="${fn:escapeXml(cartData.totalPrice.value)}"
         data-currency="${fn:escapeXml(cartData.totalPrice.currencyIso)}"
         data-order-code="${fn:escapeXml(cartData.code)}"
         data-installments-url="${request.contextPath}/checkout/multi/mercadopago/installments"
         data-pay-url="${request.contextPath}/checkout/multi/mercadopago/pay">

        <h2><spring:theme code="mercadopago.checkout.title" text="Payment"/></h2>

        <%-- Payment method selector --%>
        <div class="mp-method-selector">
            <label><input type="radio" name="mpMethod" value="CREDIT_CARD" checked/> <spring:theme code="mercadopago.method.credit" text="Credit card"/></label>
            <label><input type="radio" name="mpMethod" value="DEBIT_CARD"/> <spring:theme code="mercadopago.method.debit" text="Debit card"/></label>
            <label><input type="radio" name="mpMethod" value="PIX"/> <spring:theme code="mercadopago.method.pix" text="PIX"/></label>
            <label><input type="radio" name="mpMethod" value="BOLETO"/> <spring:theme code="mercadopago.method.boleto" text="Boleto"/></label>
            <label><input type="radio" name="mpMethod" value="MULTI_CARD"/> <spring:theme code="mercadopago.method.multicard" text="Two cards"/></label>
            <label><input type="radio" name="mpMethod" value="WALLET"/> <spring:theme code="mercadopago.method.wallet" text="Mercado Pago (saldo em conta)"/></label>
        </div>

        <%-- ================= Card panel (single card) ================= --%>
        <div class="mp-panel" id="mp-card-panel">
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.number" text="Card number"/></label>
                <%-- Secure Fields: iframes hosted by MP; raw PAN stays off our DOM --%>
                <div id="mp-cardNumber" class="mp-secure-field"></div>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.expiration" text="Expiration"/></label>
                <div id="mp-expirationDate" class="mp-secure-field"></div>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.cvv" text="Security code"/></label>
                <div id="mp-securityCode" class="mp-secure-field"></div>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.holder" text="Cardholder name"/></label>
                <input type="text" id="mp-cardholderName" class="form-control" autocomplete="off"/>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.doctype" text="Document type"/></label>
                <select id="mp-docType" class="form-control"></select>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.docnumber" text="Document number"/></label>
                <input type="text" id="mp-docNumber" class="form-control" autocomplete="off"/>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.installments" text="Installments"/></label>
                <select id="mp-installments" class="form-control"></select>
            </div>
        </div>

        <%-- ================= Multi-card panel (second card) ================= --%>
        <div class="mp-panel" id="mp-multicard-panel" style="display:none;">
            <p class="mp-help"><spring:theme code="mercadopago.multicard.help" text="Split the total across two cards. The amount on the second card is the remainder."/></p>
            <div class="form-group">
                <label><spring:theme code="mercadopago.multicard.amount1" text="Amount on card 1"/></label>
                <input type="number" step="0.01" id="mp-amount1" class="form-control"/>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.number" text="Card 2 number"/></label>
                <div id="mp-cardNumber2" class="mp-secure-field"></div>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.expiration" text="Card 2 expiration"/></label>
                <div id="mp-expirationDate2" class="mp-secure-field"></div>
            </div>
            <div class="form-group">
                <label><spring:theme code="mercadopago.card.cvv" text="Card 2 security code"/></label>
                <div id="mp-securityCode2" class="mp-secure-field"></div>
            </div>
        </div>

        <%-- Info panels for async methods --%>
        <div class="mp-panel" id="mp-pix-panel" style="display:none;">
            <p><spring:theme code="mercadopago.pix.help" text="A PIX QR code will be shown after you confirm. It expires in 30 minutes."/></p>
        </div>
        <div class="mp-panel" id="mp-boleto-panel" style="display:none;">
            <p><spring:theme code="mercadopago.boleto.help" text="A boleto will be generated after you confirm. It is valid for 3 days."/></p>
        </div>
        <div class="mp-panel" id="mp-wallet-panel" style="display:none;">
            <p><spring:theme code="mercadopago.wallet.help" text="Pay with your Mercado Pago account balance. Enter the email of your Mercado Pago account; you may be redirected to Mercado Pago to confirm."/></p>
            <div class="form-group">
                <label><spring:theme code="mercadopago.wallet.email" text="Mercado Pago account email"/></label>
                <input type="email" id="mp-wallet-email" class="form-control" autocomplete="email"/>
            </div>
        </div>

        <div class="mp-messages" id="mp-messages" role="alert"></div>

        <button type="button" id="mp-pay-button" class="btn btn-primary btn-block">
            <spring:theme code="mercadopago.pay.button" text="Pay now"/>
        </button>

        <%-- Result region populated after submission (QR code, boleto link, status) --%>
        <div class="mp-result" id="mp-result" style="display:none;"></div>
    </div>

    <script type="text/javascript"
            src="${request.contextPath}/_ui/responsive/common/js/mercadopago.checkout.js"></script>

</template:page>
