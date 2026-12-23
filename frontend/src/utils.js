export const USERS = [
  { id: 'ravi', label: 'ravi (licensed 2015)' },
  { id: 'priya', label: 'priya (licensed 2025, +10%)' },
];

export const VEHICLE_TYPES = ['SEDAN', 'SUV', 'VAN', 'PICKUP_TRUCK'];

export function formatType(type) {
  return type.replace('_', ' ');
}

export function formatMoney(amount) {
  return '$' + Number(amount).toFixed(2);
}

export function formatTime(value) {
  return value ? new Date(value).toLocaleString() : '';
}

export function daysFromToday(days) {
  const date = new Date();
  date.setDate(date.getDate() + days);
  return date.toISOString().slice(0, 10);
}
