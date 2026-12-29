/* home.js - shows the list of events with search and filters */

let allEvents = [];

async function init() {
    document.getElementById('eventsArea').innerHTML = loadingHtml('Loading events...');
    await loadNavbar('home');
    try {
        allEvents = await api('/api/events');
        render();
    } catch (error) {
        document.getElementById('eventsArea').innerHTML =
            '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

function render() {
    const search = document.getElementById('searchBox').value.trim().toLowerCase();
    const category = document.getElementById('categoryFilter').value;
    const fee = document.getElementById('feeFilter').value;

    // keep only the events that match the search text, category and fee filter
    const filtered = allEvents.filter(function (e) {
        const text = (e.title + ' ' + (e.venue || '') + ' ' + (e.organizer || '')).toLowerCase();
        const matchesSearch = text.includes(search);
        const matchesCategory = category === '' || e.category === category;
        const matchesFee = fee === '' || (fee === 'paid' ? isPaidEvent(e) : !isPaidEvent(e));
        return matchesSearch && matchesCategory && matchesFee;
    });

    const upcoming = filtered.filter(function (e) { return !isPast(e.eventDate); });
    const past = filtered.filter(function (e) { return isPast(e.eventDate); });

    let html = '';
    if (filtered.length === 0) {
        html = '<p class="empty">No events found.</p>';
    }
    if (upcoming.length > 0) {
        html += '<h2 class="section-title">Upcoming Events</h2><div class="event-grid">' +
                upcoming.map(eventCard).join('') + '</div>';
    }
    if (past.length > 0) {
        html += '<h2 class="section-title">Past Events</h2><div class="event-grid">' +
                past.map(eventCard).join('') + '</div>';
    }
    document.getElementById('eventsArea').innerHTML = html;
}

function eventCard(e) {
    const over = isPast(e.eventDate);
    const cancelled = e.status === 'CANCELLED';
    const seatsLeft = e.maxParticipants - e.registeredCount;

    let seatBadge;
    if (cancelled) seatBadge = '<span class="badge badge-red">Cancelled</span>';
    else if (over) seatBadge = '<span class="badge badge-gray">Completed</span>';
    else if (seatsLeft <= 0) seatBadge = '<span class="badge badge-red">Full</span>';
    else seatBadge = '<span class="badge badge-green">' + seatsLeft + ' seats left</span>';

    const feeBadge = isPaidEvent(e)
        ? '<span class="badge badge-orange">' + formatMoney(e.registrationFee) + '</span>'
        : '<span class="badge badge-green">Free</span>';

    let description = e.description || '';
    if (description.length > 110) description = description.substring(0, 110) + '...';

    const deadline = (e.registrationDeadline && !over && !cancelled)
        ? '<p class="meta">⏳ Register by ' + formatDate(e.registrationDeadline) + '</p>' : '';

    return '<div class="card event-card' + (over || cancelled ? ' past' : '') + '">' +
        '<div class="card-top"><span class="badge">' + escapeHtml(e.category || 'Event') + '</span>' + feeBadge + seatBadge + '</div>' +
        '<h3>' + escapeHtml(e.title) + '</h3>' +
        '<p class="meta">📅 ' + formatDate(e.eventDate) + (e.eventTime ? ' &middot; ' + escapeHtml(e.eventTime) : '') + '</p>' +
        '<p class="meta">📍 ' + escapeHtml(e.venue) + '</p>' +
        '<p class="meta">👤 ' + escapeHtml(e.organizer || 'College') + '</p>' +
        deadline +
        '<p class="desc">' + escapeHtml(description) + '</p>' +
        '<a class="btn" href="/event.html?id=' + e.id + '">View Details</a>' +
        '</div>';
}

document.getElementById('searchBox').addEventListener('input', render);
document.getElementById('categoryFilter').addEventListener('change', render);
document.getElementById('feeFilter').addEventListener('change', render);
init();
