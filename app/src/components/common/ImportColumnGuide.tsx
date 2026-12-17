import { Badge, DataTable } from "../../design-system/components";
import type { ImportColumnGuide as Column } from "../../features/user-management/api/userManagementService";

export interface ImportColumnGuideProps {
  /** The template's columns, from the server, so this guide always matches the rows check. */
  columns: Column[] | undefined;
  loading?: boolean;
  /** Shown instead of the table when the guide could not be loaded. */
  error?: string;
}

/**
 * "What to put in each column": the same notes as the Excel template's Instructions sheet, shown in the
 * import window so people can check a column without opening the file. Folded by default to keep the window short.
 */
export function ImportColumnGuide({ columns, loading = false, error }: ImportColumnGuideProps) {
  return (
    <details className="app-more-fields">
      <summary>What to put in each column</summary>
      {loading ? (
        <p className="app-hint" role="status">
          Loading the column guide…
        </p>
      ) : error ? (
        <p className="app-hint" role="alert">
          {error}
        </p>
      ) : !columns || columns.length === 0 ? (
        <p className="app-hint">The Instructions sheet in the template explains each column.</p>
      ) : (
        <DataTable
          headers={["Column", "What to write"]}
          ariaLabel="What to put in each column"
          className="max-h-[260px] overflow-y-auto"
          pagination={false}
        >
          {columns.map((column) => (
            <tr key={column.header}>
              <td>
                <strong>{column.header}</strong>
                {column.required && (
                  <div>
                    <Badge tone="warning">Required</Badge>
                  </div>
                )}
              </td>
              <td className="app-cell-lines">
                {column.note}
                {column.choices.length > 0 && (
                  <div className="app-hint">Choose from: {column.choices.join(", ")}</div>
                )}
              </td>
            </tr>
          ))}
        </DataTable>
      )}
    </details>
  );
}

export default ImportColumnGuide;
