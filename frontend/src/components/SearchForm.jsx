import { USERS } from '../utils';

export default function SearchForm({ values, onChange, onSearch, disabled }) {
  function handleChange(e) {
    onChange({ ...values, [e.target.name]: e.target.value });
  }

  function handleSubmit(e) {
    e.preventDefault();
    onSearch();
  }

  return (
    <form className="panel form" onSubmit={handleSubmit}>
      <h2>Find a car</h2>
      <label>
        User
        <select name="userId" value={values.userId} onChange={handleChange}>
          {USERS.map((user) => (
            <option key={user.id} value={user.id}>{user.label}</option>
          ))}
        </select>
      </label>
      <label>
        Pick-up date
        <input type="date" name="fromDate" value={values.fromDate} onChange={handleChange} required />
      </label>
      <label>
        Return date
        <input type="date" name="toDate" value={values.toDate} onChange={handleChange} required />
      </label>
      <label>
        Daily mileage
        <input type="number" min="0" name="dailyMileage" value={values.dailyMileage} onChange={handleChange} required />
      </label>
      <button type="submit" disabled={disabled}>Get options</button>
    </form>
  );
}
