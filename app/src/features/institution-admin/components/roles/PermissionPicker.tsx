import { useState } from "react";
import { Button, CheckboxField, EmptyState, SearchBox } from "../../../../design-system/components";
import { permissionGroup, permissionLabel } from "../../lib/permissionLabels";

type Props = {
  /** Permissions that can be ticked: the ones the person giving them holds. */
  available: readonly string[];
  selected: readonly string[];
  onChange?: (codes: string[]) => void;
  idPrefix: string;
  /** Only show what the role has: same layout, no tick boxes. */
  readOnly?: boolean;
  /** Permissions outside `available` are shown but cannot be changed. */
  lockUnavailable?: boolean;
};

/** Tick permissions by plain name, grouped by area, with search. */
export function PermissionPicker({
  available,
  selected,
  onChange,
  idPrefix,
  readOnly = false,
  lockUnavailable = false,
}: Props) {
  const [query, setQuery] = useState("");
  const codes = Array.from(new Set(readOnly ? selected : [...available, ...selected])).sort();
  const shown = codes.filter((code) =>
    `${permissionLabel(code)} ${permissionGroup(code)}`.toLowerCase().includes(query.toLowerCase()),
  );
  const groups = Array.from(new Set(shown.map(permissionGroup))).sort();
  const locked = (code: string) => lockUnavailable && !available.includes(code);
  const toggle = (code: string, on: boolean) =>
    onChange?.(on ? [...selected, code] : selected.filter((item) => item !== code));

  return (
    <div className="app-perm">
      <div className="app-perm__top">
        <SearchBox value={query} onChange={setQuery} placeholder="Search permissions" />
        <p className="app-note" aria-live="polite">
          {readOnly
            ? `${codes.length} permissions`
            : `${selected.length} of ${codes.length} chosen`}
        </p>
      </div>
      {groups.length === 0 && (
        <EmptyState title="No permissions match" description="Try another word." />
      )}
      {groups.map((group) => {
        const members = shown.filter((code) => permissionGroup(code) === group);
        const chosen = members.filter((code) => selected.includes(code)).length;
        const open = members.filter((code) => !locked(code));
        const allOn = open.length > 0 && open.every((code) => selected.includes(code));
        return (
          // While searching, every matching area is opened so the results are visible.
          <details key={group} className="app-perm__group" open={query ? true : undefined}>
            <summary>
              <span className="app-perm__name">{group}</span>
              <span className={chosen ? "app-perm__count app-perm__count--on" : "app-perm__count"}>
                {readOnly ? members.length : `${chosen} of ${members.length}`}
              </span>
            </summary>
            <div className="app-perm__body">
              {!readOnly && open.length > 0 && (
                <Button
                  type="button"
                  variant="tertiary"
                  size="sm"
                  onClick={() =>
                    onChange?.(
                      allOn
                        ? selected.filter((code) => !open.includes(code))
                        : Array.from(new Set([...selected, ...open])),
                    )
                  }
                >
                  {allOn ? "Clear all" : "Choose all"}
                </Button>
              )}
              <div className="app-perm__grid">
                {members.map((code) =>
                  readOnly ? (
                    <span key={code}>{permissionLabel(code)}</span>
                  ) : (
                    <CheckboxField
                      key={code}
                      id={`${idPrefix}-${code}`}
                      label={permissionLabel(code)}
                      checked={selected.includes(code)}
                      disabled={locked(code)}
                      onChange={(e) => toggle(code, e.target.checked)}
                    />
                  ),
                )}
              </div>
              {!readOnly && open.length < members.length && (
                <p className="app-note">
                  Greyed boxes are fixed: approval steps, locked permissions, and ones you do not
                  hold.
                </p>
              )}
            </div>
          </details>
        );
      })}
    </div>
  );
}
