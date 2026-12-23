import { useEffect, useRef, useState } from 'react';
import { cancelBooking, getBookings, getRentalOptions, modifyBooking, reserveBooking } from './api';
import { daysFromToday } from './utils';
import SearchForm from './components/SearchForm';
import OptionsTable from './components/OptionsTable';
import BookingDetails from './components/BookingDetails';
import BookingsTable from './components/BookingsTable';

const REFRESH_MS = 5000;

export default function App() {
  const [search, setSearch] = useState({
    userId: 'ravi',
    fromDate: daysFromToday(7),
    toDate: daysFromToday(12),
    dailyMileage: 100,
  });
  const [options, setOptions] = useState(null);
  const [bookings, setBookings] = useState([]);
  const [selectedId, setSelectedId] = useState(null);
  const [message, setMessage] = useState(null);
  const [loading, setLoading] = useState(false);

  // same search + same car = same idempotency key, so clicking Reserve twice doesn't book twice
  const reserveKeys = useRef({});
  const reserving = useRef(false);

  useEffect(() => {
    loadBookings();
    const timer = setInterval(loadBookings, REFRESH_MS);
    return () => clearInterval(timer);
  }, []);

  async function loadBookings() {
    try {
      setBookings(await getBookings());
    } catch {
      // keep the last list if the server is briefly unavailable
    }
  }

  async function loadOptions() {
    try {
      setOptions(await getRentalOptions(search));
    } catch (e) {
      showError(e);
    }
  }

  // options belong to one search: when the user, dates or mileage change, the old prices are no longer valid
  function handleSearchChange(values) {
    setSearch(values);
    setOptions(null);
    reserveKeys.current = {};
  }

  function showError(e) {
    setMessage({ type: 'error', text: e.message });
  }

  // runs an action, then refreshes the bookings and (if shown) the options
  async function perform(action, successText) {
    setLoading(true);
    setMessage(null);
    try {
      const result = await action();
      setMessage({ type: 'success', text: successText(result) });
      await loadBookings();
      if (options) {
        await loadOptions();
      }
      return result;
    } catch (e) {
      showError(e);
      return null;
    } finally {
      setLoading(false);
    }
  }

  async function handleSearch() {
    reserveKeys.current = {};
    setMessage(null);
    setLoading(true);
    await loadOptions();
    setLoading(false);
  }

  async function handleReserve(vehicleType) {
    if (reserving.current) {
      return;
    }
    reserving.current = true;

    const booking = { ...search, vehicleType, dailyMileage: Number(search.dailyMileage) };
    const key = JSON.stringify(booking);
    if (!reserveKeys.current[key]) {
      reserveKeys.current[key] = crypto.randomUUID();
    }

    const created = await perform(() => reserveBooking(booking, reserveKeys.current[key]), (b) => `Reserved ${b.bookingId}`);
    if (created) {
      setSelectedId(created.bookingId);
    }
    reserving.current = false;
  }

  async function handleModify(id, changes) {
    const updated = await perform(() => modifyBooking(id, changes), (b) => `Updated ${b.bookingId}`);
    return updated !== null;
  }

  function handleCancel(id) {
    perform(() => cancelBooking(id), (b) => `Cancelled ${b.bookingId}`);
  }

  const selectedBooking = bookings.find((b) => b.bookingId === selectedId);

  return (
    <div className="container">
      <header>
        <h1>Car Rental</h1>
        <span className="hint">Fleet: 3 sedans, 2 SUVs, 1 van, 1 pickup truck</span>
      </header>

      {message && <div className={'message ' + message.type}>{message.text}</div>}

      <div className="top">
        <SearchForm values={search} onChange={handleSearchChange} onSearch={handleSearch} disabled={loading} />
        <OptionsTable options={options} onReserve={handleReserve} disabled={loading} />
        <BookingDetails
          key={selectedId}
          booking={selectedBooking}
          onModify={handleModify}
          onCancel={handleCancel}
          disabled={loading}
        />
      </div>

      <BookingsTable bookings={bookings} selectedId={selectedId} onSelect={setSelectedId} />
    </div>
  );
}
