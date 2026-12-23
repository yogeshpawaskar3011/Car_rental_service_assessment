import { formatMoney, formatTime, formatType } from '../utils';

export default function BookingsTable({ bookings, selectedId, onSelect }) {
  return (
    <div className="panel">
      <h2>All bookings ({bookings.length})</h2>
      {bookings.length === 0 ? (
        <p className="hint">No bookings yet.</p>
      ) : (
        <div className="scroll">
          <table className="bookings">
            <thead>
              <tr>
                <th>Booking</th>
                <th>User</th>
                <th>Car</th>
                <th>From</th>
                <th>To</th>
                <th className="num">Miles/day</th>
                <th className="num">Total</th>
                <th>Status</th>
                <th>Updated</th>
              </tr>
            </thead>
            <tbody>
              {bookings.map((b) => (
                <tr
                  key={b.bookingId}
                  className={b.bookingId === selectedId ? 'selected' : ''}
                  onClick={() => onSelect(b.bookingId)}
                >
                  <td>{b.bookingId}</td>
                  <td>{b.userId}</td>
                  <td>{formatType(b.vehicleType)}</td>
                  <td>{b.fromDate}</td>
                  <td>{b.toDate}</td>
                  <td className="num">{b.dailyMileage}</td>
                  <td className="num">{formatMoney(b.totalAmount)}</td>
                  <td><span className={'status ' + b.status.toLowerCase()}>{b.status}</span></td>
                  <td>{formatTime(b.updatedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
