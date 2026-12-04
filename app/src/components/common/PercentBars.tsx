import "./PercentBars.css";

/**
 * Percentages (0 to 100) as one row each: name, bar, number. Plain HTML, so the numbers are always
 * readable, rows take only the height they need, and screen readers read them as a list.
 */
export function PercentBars({ title, items }: { title: string; items: { label: string; value: number }[] }) {
  return (
    <ul className="app-bars app-form" aria-label={title}>
      {items.map((item) => (
        <li key={item.label} className="app-bars__row">
          <span className="app-bars__label">{item.label}</span>
          <span className="app-bars__track" aria-hidden="true">
            <span className="app-bars__fill" style={{ width: `${Math.min(100, Math.max(0, item.value))}%` }} />
          </span>
          <strong className="app-bars__value">{item.value}%</strong>
        </li>
      ))}
    </ul>
  );
}
