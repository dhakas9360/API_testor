'use strict';

// Uses the helpers in dashboard.js, which calls showOffer once it knows the account's plan.

const RAZORPAY_SCRIPT = 'https://checkout.razorpay.com/v1/checkout.js';
let offeredTo = null; // the plan and end date that the button was last set up for

/** Shows the button with the price when this account can upgrade, or without it to pay a failed charge. */
async function showOffer(plan, proEndsAt) {
  const offer = `${plan} ${proEndsAt}`;
  if (offer === offeredTo) return;
  offeredTo = offer;
  const button = document.querySelector('#upgrade');
  button.hidden = true;
  showPaymentStatus('');
  button.disabled = false;
  if (proEndsAt) {
    button.textContent = 'Pay and keep Pro';
    button.hidden = false;
    return;
  }
  try {
    const response = await fetch(`${API}/upgrade`);
    if (response.status === 204) return;
    // Without a price the button still works, and Razorpay's window shows the price as well.
    button.textContent = response.ok ? `Upgrade to Pro: ${priceText(await response.json())}` : 'Upgrade to Pro';
    button.hidden = false;
  } catch (error) {
    console.error(error);
    offeredTo = null; // tried again at the next refresh
  }
}

function priceText({ amount, currency, period, interval }) {
  const format = new Intl.NumberFormat('en-IN', { style: 'currency', currency, trailingZeroDisplay: 'stripIfInteger' });
  const unit = period === 'yearly' ? 'year' : 'month';
  const price = format.format(amount / 10 ** format.resolvedOptions().maximumFractionDigits);
  return interval === 1 ? `${price} a ${unit}` : `${price} every ${interval} ${unit}s`;
}

function showPaymentStatus(message, bad = false) {
  const status = document.querySelector('#payment-status');
  status.textContent = message;
  status.classList.toggle('bad', bad);
}

/** Loaded only when someone wants to pay, so other visits send nothing to Razorpay. */
function loadRazorpay() {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = RAZORPAY_SCRIPT;
    script.addEventListener('load', resolve);
    script.addEventListener('error', () => {
      script.remove();
      reject(new Error('The Razorpay script did not load'));
    });
    document.head.append(script);
  });
}

/** The server asks Razorpay whether the payment arrived, and never takes this page's word for it. */
async function waitForPro() {
  showPaymentStatus('Thank you. Confirming your payment…');
  for (let attempt = 0; attempt < 5; attempt++) {
    try {
      const response = await send('POST', '/upgrade/confirm');
      if (response.ok && (await response.json()).paid) {
        await refresh();
        showPaymentStatus('Thank you. You have Pro now.');
        return;
      }
    } catch (error) {
      console.error(error);
    }
    await new Promise(resolve => setTimeout(resolve, 3000));
  }
  showPaymentStatus('Thank you. Pro starts as soon as Razorpay confirms your payment. You can close this page.');
}

document.querySelector('#upgrade').addEventListener('click', async event => {
  const button = event.currentTarget;
  button.disabled = true;
  showPaymentStatus('Opening the payment window…');
  try {
    const response = await send('POST', '/upgrade');
    if (!response.ok) {
      const problem = await problemFrom(response);
      showPaymentStatus(problem.detail ?? 'The payment could not be started. Nothing was charged.', true);
      button.disabled = false;
      return;
    }
    const checkout = await response.json();
    await loadRazorpay();
    let paid = false;
    new window.Razorpay({
      key: checkout.keyId,
      subscription_id: checkout.subscriptionId,
      ...(checkout.repair && { subscription_card_change: 1 }), // pays the failed charge, with another card if needed
      name: 'PulseWatch',
      description: 'Pro plan',
      prefill: { email: checkout.email },
      handler: () => {
        paid = true;
        button.hidden = true;
        waitForPro();
      },
      modal: {
        ondismiss: () => {
          if (paid) return;
          button.disabled = false;
          showPaymentStatus('The payment window was closed. You can try again at any time.');
        },
      },
    }).open();
    showPaymentStatus('');
  } catch (error) {
    console.error(error);
    showPaymentStatus("The payment window couldn't be opened, so nothing was charged. Try again.", true);
    button.disabled = false;
  }
});
