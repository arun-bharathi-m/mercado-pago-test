# Mercado Pago — Transparent Checkout for SAP Commerce Cloud (Hybris)

A reference implementation of the **Mercado Pago Checkout API (transparent)**
integration for SAP Commerce Cloud, targeting the Brazilian market.

> ⚠️ **All credentials in this repository are DUMMY placeholders.** Replace them
> with real values (via the Cloud Portal / a secret vault) before deploying.
> Nothing here should be pushed to production as-is.

---

## Features

| Capability | Detail |
|---|---|
| **Payment methods** | PIX, Credit card, Debit card, Boleto Bancário, Wallet, **Multi-card (2 cards)** |
| **PCI-DSS SAQ-A** | Card data is tokenized in the browser with **MP.js v2 Secure Fields**; the PAN/CVV never reach SAP Commerce |
| **Installment engine** | **BIN-based** rules: max installments, interest-free tiers, monthly interest (Price table), min amount per installment |
| **Multi-card** | **2-leg orchestration saga** with automatic compensation — if leg 2 fails, leg 1 is voided |
| **Async order gate** | Order stays `PAYMENT_PENDING` until the **webhook** confirms; no synchronous confirmation for PIX/Boleto |
| **Stock reservation TTL** | Aligned to the method: **PIX 30 min**, **Boleto 3 days** |
| **Webhook security** | HMAC-SHA256 `x-signature` validation with replay-window tolerance + idempotent processing |
| **Brazil fiscal** | LGPD consent + NF-e reference stubs (configuration flags) |

---

## Extension footprint

```
mercadopagocore        # item types, services, payment strategies, installment engine, webhook
mercadopagofacades     # storefront-facing facade + DTOs
mercadopagoaddon       # transparent-checkout UI (JSP + MP.js v2 JS) contributed as an AddOn
mercadopagobackoffice  # backoffice cockpit config for rules / payments / webhook events
resources/order-process/mp-order-process.xml   # async order business process
```

### `mercadopagocore`
- **Item types** (`resources/mercadopagocore-items.xml`): `MPPaymentInfo`,
  `MPInstallmentRule`, `MPWebhookEvent`, enums (`MPPaymentMethod`,
  `MPPaymentStatus`, `MPWebhookStatus`) and `Order` extensions
  (`mpPaymentId`, `mpStockReservationExpiry`).
- **API client**: `DefaultMercadoPagoApiClient` — bearer auth, idempotency keys,
  bounded retries on transient 5xx/timeouts, response sanitisation.
- **Strategies** (`strategy/impl`): one per method behind `MPPaymentStrategy`,
  selected by a Spring `util:map`. `MPMultiCardStrategy` implements the saga.
- **Installment engine**: `MPInstallmentRuleServiceImpl` + `MPInstallmentRuleDao`
  (most-specific BIN prefix + highest priority wins; Price-table amortization).
- **Webhook**: `MPWebhookController` (`@RestController` at
  `/mercadopagocore/webhook/mercadopago`) + `MPWebhookServiceImpl` (signature
  validation, idempotency, drives the order process).

### `mercadopagofacades`
- `MPPaymentFacade` maps `MPPaymentRequestData` / `MPPaymentResponseData` /
  `MPInstallmentData` DTOs to the core services.

### `mercadopagoaddon`
- `mercadopagoPaymentPage.jsp` renders the form using MP Secure Fields.
- `mercadopago.checkout.js` mounts Secure Fields, does live installment lookup by
  BIN, tokenizes each card and posts only tokens + non-sensitive data. Multi-card
  tokenizes **both** cards before submitting.
- `MercadoPagoCheckoutController` exposes `/select`, `/installments`, `/pay`.

### `mercadopagobackoffice`
- Cockpit config: explorer nodes + list/editor views for `MPInstallmentRule`,
  `MPPaymentInfo`, `MPWebhookEvent`.

---

## Order process (async gate)

`resources/order-process/mp-order-process.xml`

```
reserveStock -> createPayment -> waitForPaymentResult (PAYMENT_PENDING)
   |                                   |
   |                                   +-- event '<process>_mp_payment_result' (webhook)
   |                                   +-- timeout (PIX 30m / Boleto 3d, safety net PT72H)
   v
 evaluatePaymentResult
   OK       -> fraudCheck -> confirmOrder -> fulfilment -> SUCCEEDED
   NOK      -> cancelPayment -> releaseStock -> FAILED
   timeout  -> expirePayment -> releaseStock -> FAILED
```

The webhook service triggers the wait node's event, so the order is confirmed
**only** after Mercado Pago approves the payment.

---

## Configuration keys (DUMMY — replace before use)

Defined in `mercadopagocore/project.properties`:

| Key | Dummy value | Purpose |
|---|---|---|
| `mercadopago.api.base.url` | `https://api.mercadopago.com` | API base URL |
| `mercadopago.access.token` | `TEST-1234567890abcdef-dummy` | Server access token (**secret**) |
| `mercadopago.public.key` | `TEST-pub-abcdef-1234567890-dummy` | Public key exposed to MP.js |
| `mercadopago.webhook.secret` | `wh-secret-dummy-1234567890` | Webhook HMAC secret (**secret**) |
| `mercadopago.pix.expiration.minutes` | `30` | PIX expiry / stock TTL |
| `mercadopago.boleto.expiration.days` | `3` | Boleto expiry / stock TTL |
| `mercadopago.installments.default.max` | `12` | Fallback max installments |
| `mercadopago.multicard.max.cards` | `2` | Max cards in a split payment |

> Keep `access.token` and `webhook.secret` **out** of source control in real
> deployments — inject them via the Cloud Portal / environment secrets.

---

## Installation

1. Copy the four extensions into your SAP Commerce `custom/` folder (or add this
   repo as a submodule and point `<path dir="..."/>` at it).
2. Add them to `localextensions.xml`:
   ```xml
   <extension name="mercadopagocore"/>
   <extension name="mercadopagofacades"/>
   <extension name="mercadopagobackoffice"/>
   ```
3. Install the AddOn onto your storefront:
   ```bash
   ant addoninstall -Daddonnames="mercadopagoaddon" \
       -DaddonStorefront.yacceleratorstorefront="yacceleratorstorefront"
   ```
4. Register the order process (`mp-order-process.xml`) with your process
   definition resource and map the payment mode to it.
5. Set the real credentials, then:
   ```bash
   ant clean all
   ./hybrisserver.sh
   ```
6. In HAC, run a **system update** to create the new item types, then seed
   `MPInstallmentRule` rows (or import via ImpEx).
7. Configure the Mercado Pago webhook to point at
   `https://<your-host>/mercadopagocore/webhook/mercadopago`.

---

## Security & compliance notes

- **PCI-DSS SAQ-A**: only tokens cross the wire; Secure Fields keep card data in
  MP-hosted iframes.
- **Webhooks**: HMAC-SHA256 validated with a replay-tolerance window; every event
  is persisted for idempotency and audit.
- **LGPD / NF-e**: represented as configuration stubs
  (`mercadopago.fiscal.*`) — wire them to your fiscal provider before go-live.

---

## Disclaimer

Reference/sample code with placeholder credentials. Review, test and harden
before any production use.
