import { Children, cloneElement, isValidElement, useState, type CSSProperties, type HTMLAttributes, type ReactElement, type ReactNode } from "react";
import { useMediaQuery } from "../../hooks/useMediaQuery";
import { maxWidthQuery } from "../breakpoints";
import Button from "./Button";
import { Modal } from "./Modal";
import { Pagination } from "./Pagination";
import { SkeletonText } from "./Skeleton";

type TableCellElement = ReactElement<{ children?: ReactNode; colSpan?: number; rowSpan?: number }>;
type TableRowElement = ReactElement<{ children?: ReactNode; "data-no-mobile-card"?: boolean }>;

export interface DataTableProps {
  headers: string[];
  children?: ReactNode;
  empty?: boolean;
  emptyMessage?: string;
  className?: string;
  tableClassName?: string;
  ariaLabel?: string;
  loading?: boolean;
  loadingLabel?: string;
  loadingRows?: number;
  mobileCards?: boolean;
  /** Enable client-side pagination. Set false for server-paginated tables. */
  pagination?: boolean;
  pageSize?: number;
  /** Whether to show the rows per page dropdown (defaults to false for clean consistent pagination) */
  showPageSize?: boolean;
  pageSizeOptions?: number[];
  /** Clicking (or pressing Enter on) a row opens its details in a popup. Buttons and links inside a row keep working. */
  rowDetails?: boolean;
  /** Headings the person may sort by (exact header text). Sorts the rows already loaded; clicking a third time restores the order. */
  sortable?: readonly string[];
  /** Headings whose values are numbers or money: lined up on the right. */
  numeric?: readonly string[];
}

type Detail = { title: string; fields: { label: string; value: string }[] };
const INTERACTIVE = "a,button,summary,input,select,textarea,label,details,[role=button]";

const MOBILE_QUERY = maxWidthQuery("sm");
/** A last column with this heading holds the row's buttons, so it stays in view when the table scrolls sideways. */
const ACTION_HEADER = /^(actions?|to do)$/i;

type Sort = { column: number; descending: boolean };
const collator = new Intl.Collator("en-IN", { numeric: true, sensitivity: "base" });

function textOf(node: ReactNode): string {
  if (typeof node === "string" || typeof node === "number") return String(node);
  if (Array.isArray(node)) return node.map(textOf).join(" ");
  if (!isValidElement<{ children?: ReactNode; value?: unknown; label?: unknown; status?: unknown }>(node)) return "";
  const { children, label, value, status } = node.props;
  return textOf(children) || String(label ?? value ?? status ?? "");
}

const cellsOf = (row: TableRowElement) => Children.toArray(row.props.children).filter(
  (cell): cell is TableCellElement => isValidElement(cell) && (cell.type === "td" || cell.type === "th"),
);

/** A cell may give `data-sort` (an ISO date, a plain number) when its text does not sort well. */
function compareRows(a: TableRowElement, b: TableRowElement, { column, descending }: Sort) {
  const read = (row: TableRowElement) => {
    const cell = cellsOf(row)[column] as ReactElement<{ "data-sort"?: string | number; children?: ReactNode }> | undefined;
    return String(cell?.props["data-sort"] ?? textOf(cell?.props.children)).trim();
  };
  const [left, right] = [read(a), read(b)];
  if (!left || !right) return left ? -1 : right ? 1 : 0;
  const numbers = [left, right].map((value) => (/^[^\d-]{0,3}\s?-?[\d,]+(\.\d+)?\s?%?$/.test(value) ? Number(value.replace(/[^\d.-]/g, "")) : NaN));
  const order = numbers.some(Number.isNaN) ? collator.compare(left, right) : numbers[0] - numbers[1];
  return descending ? -order : order;
}

export function DataTable({
  headers, children, empty, emptyMessage = "No matching records.", className = "",
  tableClassName = "", ariaLabel, loading = false, loadingLabel = "Loading data", loadingRows = 5,
  mobileCards = true, pagination = true,
  pageSize = 10, showPageSize = true, pageSizeOptions = [10, 25, 50], rowDetails = false,
  sortable, numeric,
}: DataTableProps) {
  const [detail, setDetail] = useState<Detail | null>(null);
  const isMobile = useMediaQuery(MOBILE_QUERY);
  const [currentPage, setCurrentPage] = useState(1);
  const [selectedPageSize, setSelectedPageSize] = useState(pageSize);
  const [sort, setSort] = useState<Sort | null>(null);
  // A table with few columns does not need the full width before it starts to scroll sideways.
  const tableStyle = { "--app-table-min": `${Math.min(720, Math.max(1, headers.length) * 120)}px` } as CSSProperties;
  const numericColumns = new Set(numeric ? headers.flatMap((header, index) => (numeric.includes(header) ? [index] : [])) : []);
  if (loading) {
    const rowCount = Math.max(1, loadingRows);
    const loadingTable = (
      <div className="app-table-scroll" aria-hidden="true">
        <table className={`app-table ${tableClassName}`.trim()} style={tableStyle}>
          <thead>
            <tr>{headers.map((header, index) => (
              <th key={`${header}-${index}`} scope="col"><SkeletonText height="1rem" width="75%" /></th>
            ))}</tr>
          </thead>
          <tbody>
            {Array.from({ length: rowCount }, (_, rowIndex) => (
              <tr key={rowIndex}>
                {headers.map((_, colIndex) => (
                  <td key={colIndex}>
                    <SkeletonText height="1rem" width={colIndex === 0 ? "85%" : colIndex === headers.length - 1 ? "50%" : "70%"} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    );

    return (
      <div
        className={`app-table-wrap eds-skeleton-table-wrap ${className}`.trim()}
        role="status"
        aria-busy="true"
        aria-label={loadingLabel}
      >
        <span className="sr-only">{loadingLabel}</span>
        {loadingTable}
        {mobileCards && isMobile && (
          <div className="app-table-cards" aria-hidden="true">
            {Array.from({ length: rowCount }, (_, rowIndex) => (
              <article className="app-table-card" key={rowIndex}>
                {headers.map((header, colIndex) => {
                  const isAction = /^(actions?|action)$/i.test(header.trim());
                  return (
                    <div className={isAction ? "app-table-card__actions" : "app-table-card__field"} key={`${header}-${colIndex}`}>
                      {!isAction && <span className="app-table-card__label">{header}</span>}
                      <div className="app-table-card__value"><SkeletonText height="1rem" width="70%" /></div>
                    </div>
                  );
                })}
              </article>
            ))}
          </div>
        )}
      </div>
    );
  }

  const givenRows = Children.toArray(children).filter((child): child is TableRowElement => isValidElement(child) && child.type === "tr");
  const rows = sort ? [...givenRows].sort((a, b) => compareRows(a, b, sort)) : givenRows;
  const cardRows = rows.filter((row) => {
    if (row.props["data-no-mobile-card"]) return false;
    const cells = Children.toArray(row.props.children).filter(
      (cell): cell is TableCellElement => isValidElement(cell) && (cell.type === "td" || cell.type === "th"),
    );
    return !cells.some((cell) => Number(cell.props.colSpan ?? 1) > 1 || Number(cell.props.rowSpan ?? 1) > 1);
  });
  const pageCount = Math.max(1, Math.ceil(rows.length / selectedPageSize));
  const safePage = Math.min(currentPage, pageCount);
  // When pagination is enabled, slice the page; when pagination is false, render all rows.
  const visibleRows = pagination
    ? rows.slice((safePage - 1) * selectedPageSize, safePage * selectedPageSize)
    : rows;
  const openDetails = (element: HTMLElement) => {
    const fields = element.tagName === "TR"
      ? Array.from(element.children).map((cell, index) => ({ label: headers[index] ?? "", value: (cell.textContent ?? "").replace(/\s+/g, " ").trim() }))
      : Array.from(element.querySelectorAll(".app-table-card__field")).map((field) => ({
        label: field.querySelector(".app-table-card__label")?.textContent ?? "",
        value: (field.querySelector(".app-table-card__value")?.textContent ?? "").replace(/\s+/g, " ").trim(),
      }));
    const shown = fields.filter((field) => field.label && !/^(actions?)$/i.test(field.label.trim()));
    setDetail({ title: shown[0]?.value || "Details", fields: shown });
  };
  const decorate = (row: TableRowElement) => !rowDetails || (row.props as HTMLAttributes<HTMLElement>).onClick ? row : cloneElement(row as ReactElement<HTMLAttributes<HTMLElement>>, {
    tabIndex: 0, style: { cursor: "pointer" }, title: "Open details",
    onClick: (event) => { if (!(event.target as HTMLElement).closest(INTERACTIVE)) openDetails(event.currentTarget); },
    onKeyDown: (event) => { if ((event.key === "Enter" || event.key === " ") && event.target === event.currentTarget) { event.preventDefault(); openDetails(event.currentTarget); } },
  });
  const alignNumbers = (row: TableRowElement) => {
    if (numericColumns.size === 0) return row;
    let column = -1;
    return cloneElement(row, undefined, Children.map(row.props.children, (cell) => {
      if (!isValidElement<{ className?: string }>(cell) || (cell.type !== "td" && cell.type !== "th")) return cell;
      column += 1;
      return numericColumns.has(column) ? cloneElement(cell, { className: `${cell.props.className ?? ""} app-table__num`.trim() }) : cell;
    }));
  };
  const decoratedRows = visibleRows.map(decorate).map((row) => alignNumbers(row as TableRowElement));
  const sortBy = (column: number) => {
    setCurrentPage(1);
    setSort((now) => (now?.column !== column ? { column, descending: false } : now.descending ? null : { column, descending: true }));
  };
  const stickyActions = ACTION_HEADER.test((headers[headers.length - 1] ?? "").trim());
  const tableClass = ["app-table", tableClassName, empty ? "app-table--empty" : stickyActions ? "app-table--sticky-actions" : "", !empty && stickyActions && headers.length >= 6 && headers[0].trim() ? "app-table--sticky-name" : ""].filter(Boolean).join(" ");
  const visibleCards = decoratedRows.filter((row) => cardRows.includes(visibleRows[decoratedRows.indexOf(row)]));
  // Keep the bar while the user has picked a non-default size (e.g. 50), so the rows-per-page control never disappears.
  const paginated = pagination && (rows.length > selectedPageSize || selectedPageSize !== pageSize);

  return (
    <div className={`app-table-wrap ${className} ${mobileCards && !empty && cardRows.length > 0 ? "app-table-wrap--mobile-cards" : ""}`.trim()}>
      <div
        className="app-table-scroll"
        role="region"
        aria-label={ariaLabel ?? `Scrollable data table: ${headers.join(", ")}`}
        tabIndex={isMobile && mobileCards && !empty && cardRows.length > 0 ? -1 : 0}
        aria-hidden={isMobile && mobileCards && !empty && cardRows.length > 0 ? "true" : undefined}
      >
        <table className={tableClass} style={tableStyle}>
          <thead><tr>{headers.map((h, index) => {
            const canSort = Boolean(sortable?.includes(h)) && !empty;
            const direction = sort?.column === index ? (sort.descending ? "descending" : "ascending") : undefined;
            return (
              <th key={`${h}-${index}`} scope="col" className={numericColumns.has(index) ? "app-table__num" : undefined} aria-sort={canSort ? direction ?? "none" : undefined}>
                {canSort ? <button type="button" className="app-table__sort" onClick={() => sortBy(index)}>{h}<span aria-hidden="true">{direction === "ascending" ? "↑" : direction === "descending" ? "↓" : "↕"}</span></button> : h}
              </th>
            );
          })}</tr></thead>
          <tbody>{empty ? <tr><td colSpan={headers.length} className="app-empty-cell">{emptyMessage}</td></tr> : decoratedRows}</tbody>
        </table>
      </div>
      {mobileCards && isMobile && !empty && cardRows.length > 0 && (
        <div className="app-table-cards" role="list" aria-label={ariaLabel ?? `Data cards: ${headers.join(", ")}`}>
          {visibleCards.map((row, rowIndex) => {
            const cells = Children.toArray(row.props.children).filter((cell): cell is TableCellElement => isValidElement(cell) && (cell.type === "td" || cell.type === "th"));
            const action = row.props as unknown as HTMLAttributes<HTMLElement>;
            return <article className="app-table-card" role="listitem" key={row.key ?? rowIndex}
              onClick={action.onClick} onKeyDown={action.onKeyDown ?? (action.onClick ? (event) => { if ((event.key === "Enter" || event.key === " ") && event.target === event.currentTarget) { event.preventDefault(); event.currentTarget.click(); } } : undefined)} tabIndex={action.onClick ? 0 : undefined}
              aria-label={action["aria-label"]} style={action.onClick ? { cursor: "pointer" } : undefined}>
              {cells.map((cell, cellIndex) => {
                const header = headers[cellIndex] ?? `Field ${cellIndex + 1}`;
                const isAction = /^(actions?|action)$/i.test(header.trim());
                return <div className={isAction ? "app-table-card__actions" : "app-table-card__field"} key={cell.key ?? cellIndex}>
                  {!isAction && <span className="app-table-card__label">{header}</span>}
                  <div className="app-table-card__value">{cell.props.children}</div>
                </div>;
              })}
            </article>;
          })}
        </div>
      )}
      {detail && (
        <Modal isOpen onClose={() => setDetail(null)} title={detail.title} description="All the details of this row." size="md">
          <dl className="app-definition-grid app-form">
            {detail.fields.slice(1).map((field, index) => <div key={`${field.label}-${index}`}><dt>{field.label}</dt><dd>{field.value || "—"}</dd></div>)}
          </dl>
          <footer className="app-modal__footer"><Button variant="secondary" onClick={() => setDetail(null)}>Close</Button></footer>
        </Modal>
      )}
      {paginated && (
        <Pagination
          ariaLabel="Table pagination"
          currentPage={safePage}
          totalPages={pageCount}
          totalItems={rows.length}
          pageSize={selectedPageSize}
          currentItemsCount={visibleRows.length}
          showPageSize={showPageSize}
          pageSizeOptions={pageSizeOptions}
          onPageChange={setCurrentPage}
          onPageSizeChange={(size) => {
            setSelectedPageSize(size);
            setCurrentPage(1);
          }}
        />
      )}
    </div>
  );
}
export default DataTable;
