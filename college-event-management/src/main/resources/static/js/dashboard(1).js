/* dashboard.js - the student's own dashboard: overview, notifications, payments, profile */

let myRegistrations = [];
let myNotifications = [];
let activeTab = 'overview';

async function init() {
    const user = await loadNavbar('dashboard');
    if (!user) {
        window.location.href = '/login.html?next=' + encodeURIComponent('/dashboard.html');
        return;
    }
    if (user.role === 'ADMIN') {
        window.location.href = '/admin.html';
        return;
    }

    // the real-time stream (in common.js) calls this when a new notification arrives
    window.onNotificationsChanged = function () {
        updateTabBadge();
        if (activeTab === 'notifications') loadNotifications();
        if (activeTab === 'overview') loadOverview();
    };

    const wanted = window.location.hash.replace('#', '');
    showTab(['overview', 'notifications', 'payments', 'profile'].indexOf(wanted) >= 0 ? wanted : 'overview');
}

// ---------------------------------------------------------------- tabs
function showTab(name) {
    activeTab = name;
    document.querySelectorAll('.tab-content').forEach(function (t) { t.classList.remove('active'); });
    document.querySelectorAll('.tab-btn').forEach(function (b) { b.classList.remove('active'); });
    document.getElementById('tab-' + name).classList.add('active');
    document.getElementById('btn-' + name).classList.add('active');
    history.replaceState(null, '', '#' + name);

    if (name === 'overview') loadOverview();
    if (name === 'notifications') loadNotifications();
    if (name === 'payments') loadPayments();
    if (name === 'profile') loadProfile();
}

function updateTabBadge() {
    const el = document.getElementById('tabUnread');
    if (el) el.innerHTML = lastUnreadCount > 0 ? '<span class="badge badge-red">' + lastUnreadCount + '</span>' : '';
}

// ---------------------------------------------------------------- overview
async function loadOverview() {
    document.getElementById('statsGrid').innerHTML = loadingHtml('Loading...');
    try {
        const results = await Promise.all([
            api('/api/registrations/my'),
            api('/api/payments/my'),
            api('/api/notifications?limit=3')
        ]);
        myRegistrations = results[0];
        const payments = results[1];
        const notices = results[2];

        const upcoming = myRegistrations.filter(function (r) { return !isPast(r.eventDate) && r.eventStatus !== 'CANCELLED'; });
        const certificates = myRegistrations.filter(function (r) { return r.attended; }).length;
        const totalPaid = payments
            .filter(function (p) { return p.status === 'SUCCESS'; })
            .reduce(function (sum, p) { return sum + Number(p.amount); }, 0);

        document.getElementById('statsGrid').innerHTML =
            statCard(myRegistrations.length, 'Registrations') +
            statCard(upcoming.length, 'Upcoming events') +
            statCard(certificates, 'Certificates') +
            statCard(notices.unreadCount, 'Unread notifications') +
            statCard(formatMoney(totalPaid), 'Total paid');

        // upcoming events table
        if (upcoming.length === 0) {
            document.getElementById('upcomingTable').innerHTML =
                '<p class="empty">No upcoming events. <a href="/index.html">Browse events</a></p>';
        } else {
            let rows = '';
            upcoming.forEach(function (r) {
                rows += '<tr><td><a href="/event.html?id=' + r.eventId + '">' + escapeHtml(r.eventTitle) + '</a></td>' +
                    '<td>' + formatDate(r.eventDate) + '</td><td>' + escapeHtml(r.venue) + '</td></tr>';
            });
            document.getElementById('upcomingTable').innerHTML =
                '<table><thead><tr><th>Event</th><th>Date</th><th>Venue</th></tr></thead><tbody>' + rows + '</tbody></table>';
        }

        document.getElementById('latestNotices').innerHTML = notices.notifications.length === 0
            ? '<p class="empty">No notifications yet.</p>'
            : notices.notifications.map(noticeHtml).join('');
        updateTabBadge();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

function statCard(value, label) {
    return '<div class="card stat-card"><div class="number">' + escapeHtml(value) + '</div><div class="label">' + label + '</div></div>';
}

// ---------------------------------------------------------------- notifications
async function loadNotifications() {
    const box = document.getElementById('noticeList');
    if (myNotifications.length === 0) box.innerHTML = loadingHtml('Loading notifications...');
    try {
        const data = await api('/api/notifications?limit=100', { silent: true });
        myNotifications = data.notifications;
        setBadge(data.unreadCount);
        updateTabBadge();
        box.innerHTML = myNotifications.length === 0
            ? '<p class="empty">You have no notifications yet.</p>'
            : myNotifications.map(noticeHtml).join('');
    } catch (error) {
        box.innerHTML = '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

function noticeHtml(n) {
    const markButton = n.seen ? ''
        : '<button class="btn btn-small btn-gray" onclick="markOneRead(' + n.id + ')">Mark as read</button>';
    const viewLink = n.eventId ? ' <a class="btn btn-small" href="/event.html?id=' + n.eventId + '">View event</a>' : '';
    return '<div class="notice' + (n.seen ? '' : ' unread') + '">' +
        '<div class="n-icon">' + notificationIcon(n.type) + '</div>' +
        '<div class="n-body"><div class="n-title">' + escapeHtml(n.title) + '</div>' +
        '<div class="n-msg">' + escapeHtml(n.message) + '</div>' +
        '<div class="n-time">' + escapeHtml(n.createdAt) + '</div></div>' +
        '<div>' + markButton + viewLink + '</div></div>';
}

async function markOneRead(id) {
    try {
        const data = await api('/api/notifications/' + id + '/read', { method: 'PUT' });
        setBadge(data.unreadCount);
        refreshBell();
        loadNotifications();
        if (activeTab === 'overview') loadOverview();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// ---------------------------------------------------------------- payments
async function loadPayments() {
    const box = document.getElementById('paymentsTable');
    box.innerHTML = loadingHtml('Loading payments...');
    try {
        const list = await api('/api/payments/my');
        if (list.length === 0) {
            box.innerHTML = '<p class="empty">No payments yet. Payments appear here when you register for a paid event.</p>';
            return;
        }
        let rows = '';
        list.forEach(function (p) {
            rows += '<tr>' +
                '<td>' + escapeHtml(p.createdAt) + '</td>' +
                '<td>' + (p.eventId ? '<a href="/event.html?id=' + p.eventId + '">' + escapeHtml(p.eventTitle) + '</a>' : escapeHtml(p.eventTitle)) + '</td>' +
                '<td><b>' + formatMoney(p.amount) + '</b></td>' +
                '<td>' + paymentBadge(p.status) + (p.failureReason ? '<br><span style="font-size:12px;color:#991b1b">' + escapeHtml(p.failureReason) + '</span>' : '') + '</td>' +
                '<td class="mono">' + escapeHtml(p.orderId) + '</td>' +
                '<td class="mono">' + escapeHtml(p.paymentId || '—') + '</td>' +
                '</tr>';
        });
        box.innerHTML = '<table><thead><tr><th>Date</th><th>Event</th><th>Amount</th><th>Status</th><th>Order ID</th><th>Payment ID</th></tr></thead><tbody>' +
            rows + '</tbody></table>';
    } catch (error) {
        box.innerHTML = '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

function paymentBadge(status) {
    if (status === 'SUCCESS') return '<span class="badge badge-green">Successful</span>';
    if (status === 'FAILED') return '<span class="badge badge-red">Failed</span>';
    return '<span class="badge badge-orange">Pending</span>';
}

// ---------------------------------------------------------------- profile
async function loadProfile() {
    try {
        const results = await Promise.all([api('/api/profile'), api('/api/departments')]);
        const p = results[0];
        document.getElementById('p_email').value = p.email || '';
        document.getElementById('p_usn').value = p.usn || '';
        document.getElementById('p_name').value = p.name || '';
        document.getElementById('p_phone').value = p.phone || '';
        document.getElementById('p_semester').value = String(p.semester || 1);
        document.getElementById('p_department').innerHTML = results[1].map(function (d) {
            return '<option value="' + d.id + '"' + (d.id === p.departmentId ? ' selected' : '') + '>' +
                   escapeHtml(d.code) + ' - ' + escapeHtml(d.name) + '</option>';
        }).join('');
    } catch (error) {
        showToast(error.message, 'error');
    }
}

async function saveProfile() {
    const button = document.getElementById('saveProfileBtn');
    const name = document.getElementById('p_name').value.trim();
    const phone = document.getElementById('p_phone').value.trim();

    if (!/^[A-Za-z][A-Za-z .'-]{1,99}$/.test(name)) { showToast('Enter your full name (letters only).', 'error'); return; }
    if (phone && !/^[6-9][0-9]{9}$/.test(phone)) { showToast('Phone number must be 10 digits.', 'error'); return; }

    setBusy(button, true, 'Saving...');
    try {
        await api('/api/profile', {
            method: 'PUT',
            body: {
                name: name,
                phone: phone || null,
                semester: Number(document.getElementById('p_semester').value),
                departmentId: Number(document.getElementById('p_department').value)
            }
        });
        showToast('Profile updated', 'success');
    } catch (error) {
        showToast(error.message, 'error');
    }
    setBusy(button, false);
}

init();
