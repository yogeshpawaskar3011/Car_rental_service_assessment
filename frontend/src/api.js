const BASE_URL = '/api/carrental/v1';

async function request(path, options = {}) {
  const res = await fetch(BASE_URL + path, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...options.headers },
  });
  const data = await res.json().catch(() => null);
  if (!res.ok) {
    throw new Error(data?.detail || `Request failed (${res.status})`);
  }
  return data;
}

export function getRentalOptions({ userId, fromDate, toDate, dailyMileage }) {
  const params = new URLSearchParams({ userId, fromDate, toDate, dailyMileage });
  return request(`/rental-options?${params}`);
}

export function getBookings() {
  return request('/bookings');
}

export function reserveBooking(booking, idempotencyKey) {
  return request('/bookings', {
    method: 'POST',
    headers: { 'Idempotency-Key': idempotencyKey },
    body: JSON.stringify(booking),
  });
}

export function modifyBooking(id, changes) {
  return request(`/bookings/${id}`, { method: 'PUT', body: JSON.stringify(changes) });
}

export function cancelBooking(id) {
  return request(`/bookings/${id}`, { method: 'DELETE' });
}
