import { useCallback, useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import {
  Button,
  ErrorState,
  PageHeader,
  Panel,
  SkeletonCard,
  SkeletonText,
  StatusBadge,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { formatDay } from "../lib/formatDate";

type DetailRecord = Record<string, unknown>;

type DetailFrameProps = {
  title: string;
  description?: string;
  backTo: string;
  backLabel: string;
  load: () => Promise<DetailRecord>;
  fields: string[];
  /** Page actions, shown beside the back button. */
  actions?: ReactNode;
  /** More panels below the details, once the record is loaded. */
  extra?: (record: DetailRecord, reload: () => void) => ReactNode;
};

/** Internal ids, version numbers and raw settings mean nothing to a person, so they are never shown. */
const isInternal = (field: string) => /(Id|UserId)$|Version$|Json$/.test(field);
const fieldLabel = (field: string) =>
  field
    .replace(/([A-Z])/g, " $1")
    .toLowerCase()
    .replace(/^./, (letter) => letter.toUpperCase());
const readable = (code: string) =>
  code
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (letter) => letter.toUpperCase());

function displayValue(field: string, value: unknown): ReactNode {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (typeof value === "object") return "—";
  const text = String(value);
  if (field === "status") return <StatusBadge status={text} />;
  if (/^\d{4}-\d{2}-\d{2}/.test(text)) return formatDay(text);
  if (/^[A-Z][A-Z_]+$/.test(text)) return readable(text);
  return text;
}

export function DetailFrame({
  title,
  description,
  backTo,
  backLabel,
  load,
  fields,
  actions,
  extra,
}: DetailFrameProps) {
  const [state, setState] = useState<{ data: DetailRecord | null; error: string; busy: boolean }>({
    data: null,
    error: "",
    busy: true,
  });
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  useEffect(() => {
    let active = true;
    Promise.resolve()
      .then(() => {
        if (active) setState({ data: null, error: "", busy: true });
        return load();
      })
      .then((record) => {
        if (active) setState({ data: record, error: "", busy: false });
      })
      .catch((cause: unknown) => {
        if (active)
          setState({
            data: null,
            error: getApiErrorMessage(cause) || "Unable to load this record.",
            busy: false,
          });
      });
    return () => {
      active = false;
    };
  }, [load, attempt]);

  const { data, error, busy } = state;

  return (
    <div className="app-page">
      <PageHeader
        title={title}
        description={description ?? "Details of this record."}
        actions={
          <>
            {actions}
            <Link className="app-link" to={backTo}>
              Back to {backLabel.toLowerCase()}
            </Link>
          </>
        }
      />
      {busy && (
        <div role="status" aria-label="Loading details">
          <SkeletonCard>
            <SkeletonText lines={5} />
          </SkeletonCard>
        </div>
      )}
      {error && (
        <ErrorState
          title="Could not load this record"
          message={error}
          action={
            <Button variant="secondary" onClick={retry}>
              Try again
            </Button>
          }
        />
      )}
      {!busy && !error && data && (
        <Panel title="Details">
          <dl className="app-definition-grid app-form">
            {fields
              .filter((field) => !isInternal(field))
              .map((field) => (
                <div key={field}>
                  <dt>{fieldLabel(field)}</dt>
                  <dd>{displayValue(field, data[field])}</dd>
                </div>
              ))}
          </dl>
        </Panel>
      )}
      {!busy && !error && data && extra?.(data, retry)}
    </div>
  );
}
