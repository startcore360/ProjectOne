import { Link } from "react-router-dom";
import { Icon } from "../../components/ui/Icon";
import { cn } from "../../lib/utils";

export interface BreadcrumbItem {
  label: string;
  /** In-app route. Rendered as a router Link. */
  to?: string;
  /** Called instead of navigating (for example to go back a step in a wizard). */
  onClick?: () => void;
}

export interface BreadcrumbProps {
  items: BreadcrumbItem[];
  className?: string;
  /** Accessible name for the navigation landmark. */
  ariaLabel?: string;
}

/**
 * The trail from a hub page to the current record. The last item is the current page and is
 * never a link. Note: the app top bar already shows section context, so use this inside a page
 * only for deeper levels (hub > list > record), not as a second top-level trail.
 */
export function Breadcrumb({ items, className, ariaLabel = "Breadcrumb" }: BreadcrumbProps) {
  if (items.length === 0) return null;
  return (
    <nav aria-label={ariaLabel} className={cn("eds-breadcrumb", className)}>
      <ol className="eds-breadcrumb__list">
        {items.map((item, index) => {
          const isLast = index === items.length - 1;
          return (
            <li key={`${item.label}-${index}`} className="eds-breadcrumb__item">
                {index > 0 ? (
                  <span className="eds-breadcrumb__separator" aria-hidden="true">
                    <Icon name="chevron-right" size={14} />
                  </span>
                ) : null}
                {isLast ? (
                  <span aria-current="page" className="eds-breadcrumb__current">
                    {item.label}
                  </span>
                ) : item.to ? (
                  <Link to={item.to} className="eds-breadcrumb__link" onClick={item.onClick}>
                    {item.label}
                  </Link>
                ) : item.onClick ? (
                  <button type="button" className="eds-breadcrumb__link" onClick={item.onClick}>
                    {item.label}
                  </button>
                ) : (
                  <span className="eds-breadcrumb__text">{item.label}</span>
                )}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}

export default Breadcrumb;
