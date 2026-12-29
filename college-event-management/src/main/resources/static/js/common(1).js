/* =====================================================
   common.js  -  helper functions used by every page
   ===================================================== */

// ---------------------------------------------------------------- loading bar
let runningRequests = 0;

function getLoadingBar() {
    let bar = document.getElementById('loadingBar');
    if (!bar) {
        bar = document.createElement('div');
        bar.id = 'loadingBar';
        bar.className = 'loading-bar';
        document.body.appendChild(bar);
    }
    return bar;
}

function startLoading() {
    runningRequests++;
    getLoadingBar().classList.add('active');
}

function stopLoading() {
    runningRequests = Math.max(0, runningRequests - 1);
    if (runningRequests === 0) getLoadingBar().classList.remove('active');
}

// ---------------------------------------------------------------- calling our Java backend
// Usage:  const events = await api('/api/events');
//         await api('/api/admin/events', { method: 'POST', body: { title: 'Hello' } });
// Add  silent: true  to skip the loading bar (used for background refreshes).
async function api(url, options) {
    options = options || {};
    const settings = {
        method: options.method || 'GET',
        credentials: 'same-origin',
        // this header is required by the server for POST / PUT / DELETE (protection against CSRF)
        headers: { 'X-Requested-With': 'XMLHttpRequest' }
    };

    if (options.body !== undefined) {
        settings.headers['Content-Type'] = 'application/json';
        settings.body = JSON.stringify(options.body);
    }

    if (!options.silent) startLoading();
    let response;
    try {
        response = await fetch(url, settings);
    } catch (networkError) {
        throw new Error('Cannot reach the server. Is the Java application running?');
    } finally {
        if (!options.silent) stopLoading();
    }

    let data = null;
    try {
        data = await response.json();
    } catch (e) {
        // reply had no JSON body - that's fine
    }

    if (!response.ok) {
        // login expired -> go to the login page (but not for the login form itself)
        if (response.status === 401 && url.indexOf('/api/auth/') !== 0) {
            window.location.href = '/login.html?next=' + encodeURIComponent(window.location.pathname + window.location.search);
        }
        throw new Error((data && data.message) || 'Something went wrong. Please try again.');
    }
    return data;
}

// ---------------------------------------------------------------- small helpers
// Stops people from injecting HTML/JavaScript through names, descriptions etc.
function escapeHtml(text) {
    if (text === null || text === undefined) return '';
    return String(text)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

// "2026-12-20"  ->  "20 Dec 2026"
function formatDate(dateString) {
    if (!dateString) return '';
    const parts = dateString.split('-').map(Number);
    const date = new Date(parts[0], parts[1] - 1, parts[2]);
    return date.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
}

// true if the event date is before today
function isPast(dateString) {
    const parts = dateString.split('-').map(Number);
    const eventDay = new Date(parts[0], parts[1] - 1, parts[2]);
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    return eventDay < today;
}

// 250 -> "₹250",  99.5 -> "₹99.50"
function formatMoney(amount) {
    const n = Number(amount);
    if (isNaN(n)) return '';
    return '₹' + n.toLocaleString('en-IN', {
        minimumFractionDigits: n % 1 === 0 ? 0 : 2,
        maximumFractionDigits: 2
    });
}

function isPaidEvent(event) {
    return Number(event.registrationFee) > 0;
}

// ---------------------------------------------------------------- messages (toasts)
function showToast(message, type) {
    let box = document.getElementById('toastBox');
    if (!box) {
        box = document.createElement('div');
        box.id = 'toastBox';
        box.className = 'toast-box';
        document.body.appendChild(box);
    }
    const toast = document.createElement('div');
    toast.className = 'toast toast-' + (type || 'info');
    toast.textContent = message;               // textContent = safe, no HTML injection
    toast.onclick = function () { toast.remove(); };
    box.appendChild(toast);
    setTimeout(function () { toast.classList.add('hide'); }, 4500);
    setTimeout(function () { toast.remove(); }, 5000);
}

// older pages call showAlert(message, 'success' | 'error')
function showAlert(message, type) {
    showToast(message, type);
}

// Shows a spinner inside a button while something is happening
function setBusy(button, busy, busyText) {
    if (!button) return;
    if (busy) {
        button.dataset.originalHtml = button.innerHTML;
        button.disabled = true;
        button.innerHTML = '<span class="spinner"></span> ' + escapeHtml(busyText || 'Please wait...');
    } else {
        button.disabled = false;
        if (button.dataset.originalHtml !== undefined) button.innerHTML = button.dataset.originalHtml;
    }
}

function loadingHtml(text) {
    return '<div class="page-loading"><span class="spinner"></span><div>' + escapeHtml(text || 'Loading...') + '</div></div>';
}

// ---------------------------------------------------------------- navbar
let loggedInUser = null;

async function loadNavbar(activePage) {
    let user = null;
    try {
        const me = await api('/api/auth/me', { silent: true });
        if (me.loggedIn) user = me.user;
    } catch (e) {
        // server not reachable - show the menu as "logged out"
    }
    loggedInUser = user;

    const cls = function (name) { return activePage === name ? 'active' : ''; };
    let links = '<a href="/index.html" class="' + cls('home') + '">Events</a>';

    if (user && user.role === 'STUDENT') {
        links += '<a href="/dashboard.html" class="' + cls('dashboard') + '">Dashboard</a>';
        links += '<a href="/my-registrations.html" class="' + cls('my') + '">My Registrations</a>';
    }
    if (user && user.role === 'ADMIN') {
        links += '<a href="/admin.html" class="' + cls('admin') + '">Admin Dashboard</a>';
    }
    if (user && user.role === 'STUDENT') {
        links += bellHtml();
    }
    if (user) {
        links += '<span class="nav-user">Hi, ' + escapeHtml(user.name.split(' ')[0]) + '</span>';
        links += '<a href="#" onclick="logout(); return false;">Logout</a>';
    } else {
        links += '<a href="/login.html" class="' + cls('login') + '">Login</a>';
        links += '<a href="/register.html" class="' + cls('register') + '">Sign Up</a>';
    }

    document.getElementById('navbar').innerHTML =
        '<nav class="navbar"><div class="nav-inner">' +
        '<a href="/index.html" class="brand">🎓 CollegeEvents</a>' +
        '<button class="nav-toggle" aria-label="Menu" onclick="toggleNav()">☰</button>' +
        '<div class="nav-links" id="navLinks">' + links + '</div></div></nav>';

    if (user && user.role === 'STUDENT') startNotifications();
    return user;
}

function toggleNav() {
    document.getElementById('navLinks').classList.toggle('open');
}

async function logout() {
    try {
        await api('/api/auth/logout', { method: 'POST' });
    } catch (e) { /* ignore */ }
    window.location.href = '/index.html';
}

// ---------------------------------------------------------------- notification bell
let lastUnreadCount = 0;
let bellNotifications = [];

function bellHtml() {
    return '<div class="bell-wrap" id="bellWrap">' +
        '<button class="bell-btn" aria-label="Notifications" onclick="toggleBell(event)">🔔' +
        '<span class="bell-badge hidden" id="bellBadge">0</span></button>' +
        '<div class="bell-dropdown hidden" id="bellDropdown"></div></div>';
}

function notificationIcon(type) {
    const icons = { NEW_EVENT: '🎉', REMINDER: '⏰', DEADLINE: '⌛', EVENT_UPDATED: '✏️', CANCELLED: '❌', REGISTRATION: '✅' };
    return icons[type] || '🔔';
}

function setBadge(count) {
    lastUnreadCount = count;
    const badge = document.getElementById('bellBadge');
    if (!badge) return;
    if (count > 0) {
        badge.textContent = count > 99 ? '99+' : count;
        badge.classList.remove('hidden');
    } else {
        badge.classList.add('hidden');
    }
}

async function refreshBell() {
    try {
        const data = await api('/api/notifications?limit=6', { silent: true });
        bellNotifications = data.notifications;
        setBadge(data.unreadCount);
        renderBell();
    } catch (e) { /* ignore: bell just stays as it is */ }
}

function renderBell() {
    const box = document.getElementById('bellDropdown');
    if (!box) return;

    let items = '';
    if (bellNotifications.length === 0) {
        items = '<div class="bell-empty">No notifications yet</div>';
    } else {
        bellNotifications.forEach(function (n) {
            items += '<div class="bell-item' + (n.seen ? '' : ' unread') + '" onclick="openBellItem(' + n.id + ',' + (n.eventId || 0) + ')">' +
                '<div class="bell-icon">' + notificationIcon(n.type) + '</div><div>' +
                '<div class="bell-title">' + escapeHtml(n.title) + '</div>' +
                '<div class="bell-msg">' + escapeHtml(n.message) + '</div>' +
                '<div class="bell-time">' + escapeHtml(n.createdAt) + '</div></div></div>';
        });
    }
    box.innerHTML =
        '<div class="bell-head"><span>Notifications</span>' +
        '<button onclick="markAllNotificationsRead(event)">Mark all as read</button></div>' +
        '<div class="bell-list">' + items + '</div>' +
        '<div class="bell-foot"><a href="/dashboard.html#notifications">View all notifications</a></div>';
}

function toggleBell(event) {
    event.stopPropagation();
    const box = document.getElementById('bellDropdown');
    box.classList.toggle('hidden');
    if (!box.classList.contains('hidden')) refreshBell();
}

// click anywhere else -> close the bell
document.addEventListener('click', function (e) {
    const box = document.getElementById('bellDropdown');
    if (box && !box.classList.contains('hidden') && !e.target.closest('#bellWrap')) {
        box.classList.add('hidden');
    }
});

async function openBellItem(id, eventId) {
    try {
        await api('/api/notifications/' + id + '/read', { method: 'PUT', silent: true });
    } catch (e) { /* ignore */ }
    if (eventId) {
        window.location.href = '/event.html?id=' + eventId;
    } else {
        refreshBell();
    }
}

async function markAllNotificationsRead(event) {
    if (event) event.stopPropagation();
    try {
        await api('/api/notifications/read-all', { method: 'PUT' });
        await refreshBell();
        if (typeof window.onNotificationsChanged === 'function') window.onNotificationsChanged();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// Real-time: the server pushes a message through this connection whenever a notification arrives.
function startNotifications() {
    refreshBell();
    setInterval(refreshBell, 60000);   // safety net: also check every minute

    if (!window.EventSource) return;
    const stream = new EventSource('/api/notifications/stream');

    stream.addEventListener('init', function (e) {
        setBadge(JSON.parse(e.data).unread);
    });

    stream.addEventListener('notification', function (e) {
        const data = JSON.parse(e.data);
        const hasNew = data.unread > lastUnreadCount;
        setBadge(data.unread);
        refreshBell();
        if (hasNew && data.title) showToast('🔔 ' + data.title, 'info');
        if (typeof window.onNotificationsChanged === 'function') window.onNotificationsChanged();
    });

    stream.onerror = function () {
        // the browser reconnects by itself; stop only if we were logged out
        if (stream.readyState === EventSource.CLOSED) stream.close();
    };
}
