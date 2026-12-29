/* event.js - details of one event + registration (free) / "Pay and Register" (paid) */

const eventId = new URLSearchParams(window.location.search).get('id');
let currentEvent = null;
let eventUser = null;
let alreadyRegistered = false;
let confirmation = null;       // filled after a verified payment

async function init() {
    document.getElementById('eventArea').innerHTML = loadingHtml('Loading event...');
    eventUser = await loadNavbar('home');

    try {
        currentEvent = await api('/api/events/' + encodeURIComponent(eventId));

        // For students: check if they have already registered for this event
        if (eventUser && eventUser.role === 'STUDENT') {
            const mine = await api('/api/registrations/my');
            alreadyRegistered = mine.some(function (r) { return String(r.eventId) === String(eventId); });
        }
        render();
    } catch (error) {
        document.getElementById('eventArea').innerHTML =
            '<div class="alert alert-error">' + escapeHtml(error.message) +
            '</div><p><a href="/index.html">&larr; Back to events</a></p>';
    }
}

function render() {
    const e = currentEvent;
    const seatsLeft = e.maxParticipants - e.registeredCount;

    let statusBadge = '';
    if (e.status === 'PENDING') statusBadge = '<span class="badge badge-orange">Pending approval (only admin can see this)</span>';
    if (e.status === 'CANCELLED') statusBadge = '<span class="badge badge-red">Cancelled</span>';

    document.getElementById('eventArea').innerHTML =
        '<div class="card detail-card">' +
        '<a href="/index.html">&larr; Back to events</a><br>' +
        '<span class="badge" style="margin-top:12px">' + escapeHtml(e.category || 'Event') + '</span> ' + statusBadge +
        '<h1>' + escapeHtml(e.title) + '</h1>' +
        '<div class="detail-grid">' +
            item('Date', formatDate(e.eventDate)) +
            item('Time', e.eventTime || 'To be announced') +
            item('Venue', e.venue) +
            item('Organizer', e.organizer || 'College') +
            item('Seats', e.registeredCount + ' registered of ' + e.maxParticipants) +
            item('Register by', e.registrationDeadline ? formatDate(e.registrationDeadline) : 'Until the event date') +
        '</div>' +
        '<h3>About this event</h3>' +
        '<p class="detail-desc">' + escapeHtml(e.description || 'No description provided.') + '</p>' +
        '<div id="actionArea">' + actionHtml(seatsLeft) + '</div>' +
        '</div>';
}

function item(label, value) {
    return '<div class="detail-item"><div class="label">' + label + '</div><div class="value">' +
           escapeHtml(value) + '</div></div>';
}

// The registration fee is shown BEFORE the student pays
function feeBox() {
    return '<div class="fee-box"><div><div style="font-size:13px;color:#92400e">Registration fee</div>' +
           '<div class="fee-amount">' + formatMoney(currentEvent.registrationFee) + '</div></div>' +
           '<div style="font-size:13px;color:#92400e;max-width:260px">Your registration is confirmed only after the payment is verified by our server.</div></div>';
}

// Decides which button/message to show at the bottom
function actionHtml(seatsLeft) {
    const paid = isPaidEvent(currentEvent);

    if (confirmation) return confirmationHtml();

    if (!eventUser) {
        const next = encodeURIComponent('/event.html?id=' + eventId);
        return (paid ? feeBox() : '') + '<a class="btn" href="/login.html?next=' + next + '">Login to Register</a>';
    }
    if (eventUser.role === 'ADMIN') {
        return '<div class="alert alert-info">You are logged in as admin. Students register from their own accounts.</div>';
    }
    if (alreadyRegistered) {
        return '<div class="alert alert-success">✔ You are registered for this event.</div>' +
               '<a class="btn btn-gray" href="/my-registrations.html">Go to My Registrations</a>';
    }
    if (currentEvent.status === 'CANCELLED') {
        return '<div class="alert alert-error">This event has been cancelled.</div>';
    }
    if (currentEvent.status !== 'APPROVED') {
        return '<div class="alert alert-info">This event is not open for registration.</div>';
    }
    if (isPast(currentEvent.eventDate)) {
        return '<div class="alert alert-info">This event is over. Registration is closed.</div>';
    }
    if (currentEvent.registrationDeadline && isPast(currentEvent.registrationDeadline)) {
        return '<div class="alert alert-info">The registration deadline for this event has passed.</div>';
    }
    if (seatsLeft <= 0) {
        return '<div class="alert alert-error">Sorry, this event is full.</div>';
    }
    if (paid) {
        return feeBox() +
            '<button class="btn btn-green" id="payBtn" onclick="payAndRegister()">Pay ' + formatMoney(currentEvent.registrationFee) + ' &amp; Register</button>';
    }
    return '<button class="btn btn-green" id="registerBtn" onclick="registerFree()">Register for this Event</button>';
}

// ------------------------------------------------------------------ FREE event
async function registerFree() {
    const button = document.getElementById('registerBtn');
    setBusy(button, true, 'Registering...');
    try {
        const result = await api('/api/registrations/event/' + encodeURIComponent(eventId), { method: 'POST' });
        showToast(result.message, 'success');
        await reloadEvent();
    } catch (error) {
        showToast(error.message, 'error');
        setBusy(button, false);
    }
}

async function reloadEvent() {
    currentEvent = await api('/api/events/' + encodeURIComponent(eventId));
    alreadyRegistered = true;
    render();
}

// ------------------------------------------------------------------ PAID event
async function payAndRegister() {
    const button = document.getElementById('payBtn');
    setBusy(button, true, 'Preparing payment...');
    try {
        // 1. the server creates the order (the AMOUNT comes from the database, not from the browser)
        const order = await api('/api/payments/create-order', {
            method: 'POST',
            body: { eventId: Number(eventId) }
        });
        setBusy(button, false);

        if (order.demoMode) {
            openDemoPayment(order);
        } else {
            await openRazorpay(order);
        }
    } catch (error) {
        showToast(error.message, 'error');
        setBusy(button, false);
    }
}

// ---- REAL Razorpay checkout popup ----
function loadRazorpayScript() {
    return new Promise(function (resolve, reject) {
        if (window.Razorpay) { resolve(); return; }
        const script = document.createElement('script');
        script.src = 'https://checkout.razorpay.com/v1/checkout.js';
        script.onload = resolve;
        script.onerror = function () { reject(new Error('Could not load the payment window. Check your internet connection.')); };
        document.body.appendChild(script);
    });
}

async function openRazorpay(order) {
    await loadRazorpayScript();

    const options = {
        key: order.keyId,
        amount: order.amount,
        currency: order.currency,
        name: 'ATME College Events',
        description: order.eventTitle,
        order_id: order.orderId,
        prefill: { name: order.studentName, email: order.email },
        theme: { color: '#4f46e5' },

        // payment finished in the popup -> now the SERVER verifies it
        handler: function (response) {
            verifyPayment(response.razorpay_order_id, response.razorpay_payment_id, response.razorpay_signature);
        },
        modal: {
            ondismiss: function () {
                showToast('Payment window closed. You have not been charged.', 'info');
            }
        }
    };

    const popup = new window.Razorpay(options);
    popup.on('payment.failed', function (response) {
        reportFailure(order.orderId, response.error && response.error.description);
    });
    popup.open();
}

// The browser only SAYS the payment is done. The server checks the signature itself.
async function verifyPayment(orderId, paymentId, signature) {
    document.getElementById('actionArea').innerHTML = loadingHtml('Verifying your payment...');
    try {
        confirmation = await api('/api/payments/verify', {
            method: 'POST',
            body: { orderId: orderId, paymentId: paymentId, signature: signature }
        });
        alreadyRegistered = true;
        currentEvent = await api('/api/events/' + encodeURIComponent(eventId));
        showToast('Payment verified. Registration confirmed!', 'success');
        render();
    } catch (error) {
        showToast(error.message, 'error');
        document.getElementById('actionArea').innerHTML =
            '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>' + actionHtml(currentEvent.maxParticipants - currentEvent.registeredCount);
    }
}

async function reportFailure(orderId, reason) {
    try {
        await api('/api/payments/failed', { method: 'POST', body: { orderId: orderId, reason: reason || 'Payment failed' }, silent: true });
    } catch (e) { /* ignore */ }
    showToast('Payment failed. You can try again.', 'error');
}

// ---- DEMO payment popup (used only when no Razorpay keys are configured) ----
function openDemoPayment(order) {
    const back = document.createElement('div');
    back.className = 'modal-back';
    back.id = 'demoModal';
    back.innerHTML =
        '<div class="modal">' +
        '<span class="demo-tag">DEMO PAYMENT MODE</span>' +
        '<h3>' + escapeHtml(order.eventTitle) + '</h3>' +
        '<p style="color:#6b7280;font-size:14px">No real money is used. This screen replaces the Razorpay popup because no Razorpay keys are set.</p>' +
        '<div class="pay-amount">' + formatMoney(order.amount / 100) + '</div>' +
        '<div class="modal-actions">' +
            '<button class="btn btn-green" id="demoPayBtn">Pay ' + formatMoney(order.amount / 100) + ' (Demo)</button>' +
            '<button class="btn btn-red" id="demoFailBtn">Simulate a failed payment</button>' +
            '<button class="btn btn-gray" id="demoCancelBtn">Cancel</button>' +
        '</div></div>';
    document.body.appendChild(back);

    function close() { back.remove(); }

    document.getElementById('demoCancelBtn').onclick = function () {
        close();
        showToast('Payment cancelled. You have not been charged.', 'info');
    };

    document.getElementById('demoFailBtn').onclick = async function () {
        close();
        try {
            await api('/api/payments/demo-pay', { method: 'POST', body: { orderId: order.orderId, success: false } });
        } catch (e) { /* ignore */ }
        showToast('Payment failed (simulated). You can try again.', 'error');
    };

    document.getElementById('demoPayBtn').onclick = async function () {
        close();
        document.getElementById('actionArea').innerHTML = loadingHtml('Processing payment...');
        try {
            // the server pretends to be the gateway and then runs the SAME verification as a real payment
            confirmation = await api('/api/payments/demo-pay', {
                method: 'POST',
                body: { orderId: order.orderId, success: true }
            });
            alreadyRegistered = true;
            currentEvent = await api('/api/events/' + encodeURIComponent(eventId));
            showToast('Payment verified. Registration confirmed!', 'success');
            render();
        } catch (error) {
            showToast(error.message, 'error');
            render();
        }
    };
}

// ---- registration confirmation (shown only after the server verified the payment) ----
function confirmationHtml() {
    const c = confirmation;
    return '<div class="confirm-box">' +
        '<h3>✅ Payment successful - registration confirmed</h3>' +
        '<table>' +
        '<tr><td>Registration No.</td><td><b>#' + escapeHtml(c.registrationId) + '</b></td></tr>' +
        '<tr><td>Event</td><td>' + escapeHtml(c.eventTitle) + '</td></tr>' +
        '<tr><td>Date &amp; Venue</td><td>' + escapeHtml(formatDate(c.eventDate)) + ', ' + escapeHtml(c.venue) + '</td></tr>' +
        '<tr><td>Amount paid</td><td><b>' + formatMoney(c.amount) + '</b></td></tr>' +
        '<tr><td>Payment ID</td><td class="mono">' + escapeHtml(c.paymentId) + '</td></tr>' +
        '<tr><td>Order ID</td><td class="mono">' + escapeHtml(c.orderId) + '</td></tr>' +
        '</table></div>' +
        '<a class="btn" href="/dashboard.html#payments">View payment history</a> ' +
        '<a class="btn btn-gray" href="/my-registrations.html">My Registrations</a>';
}

init();
