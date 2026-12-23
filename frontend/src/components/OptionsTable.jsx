import { formatMoney, formatType } from '../utils';

export default function OptionsTable({ options, onReserve, disabled }) {
  if (!options) {
    return null;
  }

  return (
    <div className="panel">
      <h2>Available cars</h2>
      {options.length === 0 ? (
        <p className="hint">No cars available for these dates.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>Type</th>
              <th className="num">Total</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {options.map((option) => (
              <tr key={option.vehicleType}>
                <td>{formatType(option.vehicleType)}</td>
                <td className="num">{formatMoney(option.totalAmount)}</td>
                <td className="num">
                  <button onClick={() => onReserve(option.vehicleType)} disabled={disabled}>
                    Reserve
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
