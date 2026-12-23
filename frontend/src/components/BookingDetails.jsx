import { useState } from 'react';
import { VEHICLE_TYPES, formatMoney, formatTime, formatType } from '../utils';

export default function BookingDetails({ booking, onModify, onCancel, disabled }) {
  const [form, setForm] = useState(null);

  if (!booking) {
    return null;
  }

  const isCancelled = booking.status === 'CANCELLED';

  function startEdit() {
    setForm({
      vehicleType: booking.vehicleType,
      fromDate: booking.fromDate,
      toDate: booking.toDate,
      dailyMileage: booking.dailyMileage,
    });
  }

  function handleChange(e) {
    setForm({ ...form, [e.target.name]: e.target.value });
  }

  async function handleSave(e) {
    e.preventDefault();
    const ok = await onModify(booking.bookingId, { ...form, dailyMileage: Number(form.dailyMileage) });
    if (ok) {
      setForm(null);
    }
  }

  return (
    <div className="panel">
      <h2>Booking {booking.bookingId}</h2>
      <table className="details">
        <tbody>
          <tr><th>Status</th><td><span className={'status ' + booking.status.toLowerCase()}>{booking.status}</span></td></tr>
          <tr><th>User</th><td>{booking.userId}</td></tr>
          <tr><th>Car</th><td>{formatType(booking.vehicleType)}</td></tr>
          <tr><th>Dates</th><td>{booking.fromDate} to {booking.toDate}</td></tr>
          <tr><th>Daily mileage</th><td>{booking.dailyMileage}</td></tr>
          <tr><th>Total</th><td><strong>{formatMoney(booking.totalAmount)}</strong></td></tr>
          <tr><th>Created</th><td>{formatTime(booking.createdAt)}</td></tr>
          <tr><th>Updated</th><td>{formatTime(booking.updatedAt)}</td></tr>
        </tbody>
      </table>

      {!isCancelled && !form && (
        <div className="buttons">
          <button onClick={startEdit} disabled={disabled}>Modify</button>
          <button className="danger" onClick={() => onCancel(booking.bookingId)} disabled={disabled}>
            Cancel booking
          </button>
        </div>
      )}

      {form && (
        <form className="form edit" onSubmit={handleSave}>
          <label>
            Car
            <select name="vehicleType" value={form.vehicleType} onChange={handleChange}>
              {VEHICLE_TYPES.map((type) => (
                <option key={type} value={type}>{formatType(type)}</option>
              ))}
            </select>
          </label>
          <label>
            Pick-up date
            <input type="date" name="fromDate" value={form.fromDate} onChange={handleChange} required />
          </label>
          <label>
            Return date
            <input type="date" name="toDate" value={form.toDate} onChange={handleChange} required />
          </label>
          <label>
            Daily mileage
            <input type="number" min="0" name="dailyMileage" value={form.dailyMileage} onChange={handleChange} required />
          </label>
          <div className="buttons">
            <button type="submit" disabled={disabled}>Save</button>
            <button type="button" className="secondary" onClick={() => setForm(null)}>Back</button>
          </div>
        </form>
      )}
    </div>
  );
}
