/*
 * Mercado Pago transparent checkout - MP.js v2 integration.
 *
 * Responsibilities (all client-side, PCI-DSS SAQ-A):
 *   - Mount MP Secure Fields (card number / expiry / CVV live in MP-hosted
 *     iframes; the raw PAN never touches our DOM or server).
 *   - Live installment lookup by BIN.
 *   - Generate a one-time card token per card and POST only the token(s) plus
 *     non-sensitive payer/installment data to the storefront.
 *   - For multi-card, tokenize BOTH cards before submitting so the server-side
 *     2-leg saga can run.
 */
(function () {
  'use strict';

  var root = document.getElementById('mp-checkout');
  if (!root) {
    return;
  }

  var cfg = {
    publicKey: root.getAttribute('data-public-key'),
    locale: root.getAttribute('data-locale') || 'pt-BR',
    amount: parseFloat(root.getAttribute('data-amount')),
    currency: root.getAttribute('data-currency') || 'BRL',
    orderCode: root.getAttribute('data-order-code'),
    installmentsUrl: root.getAttribute('data-installments-url'),
    payUrl: root.getAttribute('data-pay-url')
  };

  if (typeof MercadoPago === 'undefined') {
    showMessage('Mercado Pago SDK failed to load. Please retry.', true);
    return;
  }

  var mp = new MercadoPago(cfg.publicKey, { locale: cfg.locale });
  var fields = {};       // primary card secure fields
  var fields2 = {};      // second card (multi-card)
  var currentBin = null;

  init();

  function init() {
    mountPrimaryFields();
    populateDocTypes();
    bindMethodSwitch();
    document.getElementById('mp-pay-button').addEventListener('click', onPay);
  }

  /* ------------------------ Secure Fields ------------------------ */
  function mountPrimaryFields() {
    fields.cardNumber = mp.fields.create('cardNumber').mount('mp-cardNumber');
    fields.expirationDate = mp.fields.create('expirationDate').mount('mp-expirationDate');
    fields.securityCode = mp.fields.create('securityCode').mount('mp-securityCode');

    // React to BIN changes to refresh installment options.
    fields.cardNumber.on('binChange', function (data) {
      var bin = data && data.bin ? data.bin : null;
      if (bin && bin !== currentBin) {
        currentBin = bin;
        refreshInstallments(bin, cfg.amount);
      }
    });
  }

  function mountSecondaryFields() {
    if (fields2.cardNumber) {
      return; // already mounted
    }
    fields2.cardNumber = mp.fields.create('cardNumber').mount('mp-cardNumber2');
    fields2.expirationDate = mp.fields.create('expirationDate').mount('mp-expirationDate2');
    fields2.securityCode = mp.fields.create('securityCode').mount('mp-securityCode2');
  }

  /* ------------------------ Doc types ------------------------ */
  function populateDocTypes() {
    mp.getIdentificationTypes()
      .then(function (types) {
        var sel = document.getElementById('mp-docType');
        sel.innerHTML = '';
        types.forEach(function (t) {
          var opt = document.createElement('option');
          opt.value = t.id;
          opt.textContent = t.name;
          sel.appendChild(opt);
        });
      })
      .catch(function (e) {
        console.error('MP getIdentificationTypes failed', e);
      });
  }

  /* ------------------------ Installments ------------------------ */
  function refreshInstallments(bin, amount) {
    var url = cfg.installmentsUrl + '?bin=' + encodeURIComponent(bin) +
      '&amount=' + encodeURIComponent(amount) + '&currency=' + encodeURIComponent(cfg.currency);
    fetch(url, { headers: { 'Accept': 'application/json' } })
      .then(function (r) { return r.json(); })
      .then(function (options) {
        var sel = document.getElementById('mp-installments');
        sel.innerHTML = '';
        (options || []).forEach(function (o) {
          var opt = document.createElement('option');
          opt.value = o.installments;
          opt.textContent = o.label || (o.installments + 'x');
          sel.appendChild(opt);
        });
      })
      .catch(function (e) {
        console.error('Installment lookup failed', e);
      });
  }

  /* ------------------------ Method switching ------------------------ */
  function bindMethodSwitch() {
    var radios = root.querySelectorAll('input[name="mpMethod"]');
    radios.forEach(function (r) {
      r.addEventListener('change', function () { renderPanels(selectedMethod()); });
    });
    renderPanels(selectedMethod());
  }

  function renderPanels(method) {
    toggle('mp-card-panel', method === 'CREDIT_CARD' || method === 'DEBIT_CARD' || method === 'MULTI_CARD');
    toggle('mp-multicard-panel', method === 'MULTI_CARD');
    toggle('mp-pix-panel', method === 'PIX');
    toggle('mp-boleto-panel', method === 'BOLETO');
    toggle('mp-wallet-panel', method === 'WALLET');
    if (method === 'MULTI_CARD') {
      mountSecondaryFields();
    }
  }

  function selectedMethod() {
    var checked = root.querySelector('input[name="mpMethod"]:checked');
    return checked ? checked.value : 'CREDIT_CARD';
  }

  /* ------------------------ Submit ------------------------ */
  function onPay() {
    clearMessage();
    var method = selectedMethod();
    setBusy(true);

    var flow;
    if (method === 'PIX' || method === 'BOLETO') {
      flow = payTokenless(method);
    } else if (method === 'WALLET') {
      flow = payWallet();
    } else if (method === 'MULTI_CARD') {
      flow = payMultiCard();
    } else {
      flow = paySingleCard(method);
    }

    flow
      .then(handleResponse)
      .catch(function (err) {
        console.error('MP payment error', err);
        showMessage(errText(err), true);
      })
      .finally(function () { setBusy(false); });
  }

  function payTokenless(method) {
    return postPayment({
      orderCode: cfg.orderCode,
      paymentMethod: method,
      amount: cfg.amount,
      currency: cfg.currency,
      payerEmail: null,
      payerDocumentType: valueOf('mp-docType'),
      payerDocumentNumber: valueOf('mp-docNumber')
    });
  }

  /*
   * Wallet (account_money): no card token. Requires the shopper's Mercado Pago
   * account email. The server may return a redirectUrl to complete on MP.
   */
  function payWallet() {
    var email = valueOf('mp-wallet-email');
    if (!email || email.indexOf('@') < 0) {
      return Promise.reject(new Error('Enter the email of your Mercado Pago account.'));
    }
    return postPayment({
      orderCode: cfg.orderCode,
      paymentMethod: 'WALLET',
      amount: cfg.amount,
      currency: cfg.currency,
      payerEmail: email,
      payerDocumentType: valueOf('mp-docType'),
      payerDocumentNumber: valueOf('mp-docNumber')
    });
  }

  function paySingleCard(method) {
    return mp.fields.createCardToken({
      cardholderName: valueOf('mp-cardholderName'),
      identificationType: valueOf('mp-docType'),
      identificationNumber: valueOf('mp-docNumber')
    }).then(function (token) {
      return postPayment({
        orderCode: cfg.orderCode,
        paymentMethod: method,
        amount: cfg.amount,
        currency: cfg.currency,
        cardToken: token.id,
        cardBin: currentBin,
        installments: parseInt(valueOf('mp-installments') || '1', 10),
        payerDocumentType: valueOf('mp-docType'),
        payerDocumentNumber: valueOf('mp-docNumber')
      });
    });
  }

  /*
   * Multi-card: tokenize the primary card, then the secondary card, and submit
   * both legs. The server runs the 2-leg saga (voids leg 1 if leg 2 fails).
   */
  function payMultiCard() {
    var amount1 = parseFloat(valueOf('mp-amount1'));
    if (isNaN(amount1) || amount1 <= 0 || amount1 >= cfg.amount) {
      return Promise.reject(new Error('Amount on card 1 must be between 0 and the order total.'));
    }
    var amount2 = round2(cfg.amount - amount1);

    var token1 = mp.fields.createCardToken({
      cardholderName: valueOf('mp-cardholderName'),
      identificationType: valueOf('mp-docType'),
      identificationNumber: valueOf('mp-docNumber')
    });

    return token1.then(function (t1) {
      // Tokenize the second card using its own mounted secure fields.
      return mp.fields.createCardToken({ fields: fields2 }).then(function (t2) {
        return postPayment({
          orderCode: cfg.orderCode,
          paymentMethod: 'MULTI_CARD',
          amount: cfg.amount,
          currency: cfg.currency,
          payerDocumentType: valueOf('mp-docType'),
          payerDocumentNumber: valueOf('mp-docNumber'),
          cardLegs: [
            { cardToken: t1.id, cardBin: currentBin, amount: round2(amount1), installments: 1 },
            { cardToken: t2.id, amount: amount2, installments: 1 }
          ]
        });
      });
    });
  }

  function postPayment(body) {
    return fetch(cfg.payUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept': 'application/json' },
      body: JSON.stringify(body)
    }).then(function (r) {
      if (!r.ok) {
        return r.text().then(function (t) { throw new Error(t || ('HTTP ' + r.status)); });
      }
      return r.json();
    });
  }

  /* ------------------------ Result rendering ------------------------ */
  function handleResponse(resp) {
    var el = document.getElementById('mp-result');
    el.style.display = 'block';
    if (resp.approved) {
      el.innerHTML = '<div class="mp-approved">Payment approved. Order confirmed.</div>';
    } else if (resp.redirectUrl) {
      el.innerHTML =
        '<div class="mp-redirect"><p>Complete your payment on Mercado Pago:</p>' +
        '<a class="btn btn-primary" href="' + resp.redirectUrl + '" rel="noopener">' +
        'Continuar no Mercado Pago</a></div>';
      window.location.assign(resp.redirectUrl);
    } else if (resp.pixQrCodeBase64) {
      el.innerHTML =
        '<div class="mp-pix"><p>Scan the PIX QR code (expires soon):</p>' +
        '<img alt="PIX QR" src="data:image/png;base64,' + resp.pixQrCodeBase64 + '"/>' +
        '<textarea readonly class="mp-pix-copy">' + (resp.pixQrCode || '') + '</textarea></div>';
    } else if (resp.boletoUrl) {
      el.innerHTML =
        '<div class="mp-boleto"><a href="' + resp.boletoUrl + '" target="_blank" rel="noopener">' +
        'Open your boleto</a><p>Barcode: ' + (resp.boletoBarcode || '') + '</p></div>';
    } else if (resp.pending) {
      el.innerHTML = '<div class="mp-pending">Payment pending confirmation. We will update your order shortly.</div>';
    } else {
      el.innerHTML = '<div class="mp-rejected">Payment not approved: ' +
        (resp.statusDetail || resp.status || 'unknown') + '</div>';
    }
  }

  /* ------------------------ Helpers ------------------------ */
  function toggle(id, show) {
    var el = document.getElementById(id);
    if (el) { el.style.display = show ? 'block' : 'none'; }
  }
  function valueOf(id) {
    var el = document.getElementById(id);
    return el ? el.value : null;
  }
  function round2(n) { return Math.round(n * 100) / 100; }
  function setBusy(b) {
    var btn = document.getElementById('mp-pay-button');
    if (btn) { btn.disabled = b; }
  }
  function showMessage(msg, isError) {
    var el = document.getElementById('mp-messages');
    el.textContent = msg;
    el.className = 'mp-messages ' + (isError ? 'mp-error' : 'mp-info');
  }
  function clearMessage() { showMessage('', false); }
  function errText(err) {
    if (err && err.message) { return err.message; }
    if (Array.isArray(err)) { return err.map(function (e) { return e.message || e.code; }).join('; '); }
    return 'Payment failed. Please review your details and try again.';
  }
})();
