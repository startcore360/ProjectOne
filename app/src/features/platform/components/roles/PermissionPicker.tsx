import { Badge, CheckboxField, SelectField } from "../../../../design-system/components";
import type { PlatformRole } from "../../api/platformUserService";
import { baseLimitReason, type AccessMode, type ActionCatalogItem } from "../../api/platformRoleService";

export interface PermissionPickerProps {
  catalog: ActionCatalogItem[];
  base: PlatformRole;
  selected: Record<string, AccessMode>;
  onChange: (next: Record<string, AccessMode>) => void;
  showAccessMode?: boolean;
  readOnly?: boolean;
}

export function PermissionPicker({
  catalog,
  base,
  selected,
  onChange,
  showAccessMode = true,
  readOnly = false,
}: PermissionPickerProps) {
  const modules = [...new Set(catalog.map((item) => item.moduleName))];

  const toggle = (actionCode: string, checked: boolean) => {
    const next = { ...selected };
    if (checked) next[actionCode] = "SHARED";
    else delete next[actionCode];
    onChange(next);
  };

  return (
    <div className="app-form-field" style={{ maxHeight: "min(36vh, 320px)", overflowY: "auto" }}>
      {modules.map((moduleName) => (
        <fieldset key={moduleName} style={{ border: 0, margin: 0, padding: 0, minWidth: 0 }}>
          <legend className="app-field-hint" style={{ padding: "var(--space-2) 0" }}>
            {moduleName}
          </legend>
          {catalog
            .filter((item) => item.moduleName === moduleName)
            .map((item) => {
              const lockedReason = item.lockedReason ?? baseLimitReason(item.actionCode, base);
              const isOn = item.actionCode in selected;
              return (
                <div
                  key={item.actionCode}
                  style={{
                    display: "flex",
                    flexWrap: "wrap",
                    alignItems: "center",
                    justifyContent: "space-between",
                    gap: "var(--space-2)",
                    padding: "var(--space-2) 0",
                    borderTop: "1px solid var(--color-border)",
                  }}
                >
                  <CheckboxField
                    id={`permission-${item.actionCode}`}
                    className="permission-picker__checkbox"
                    checked={isOn}
                    disabled={readOnly || !!lockedReason}
                    title={lockedReason ?? undefined}
                    onChange={(e) => toggle(item.actionCode, e.target.checked)}
                    label={
                      <span>
                        {item.description}
                        {item.sensitive && (
                          <>
                            {" "}
                            <Badge tone="warning">Sensitive</Badge>
                          </>
                        )}
                        <small className="app-cell-sub">{lockedReason ?? item.actionCode}</small>
                      </span>
                    }
                  />
                  {lockedReason ? (
                    <Badge tone="neutral">Locked</Badge>
                  ) : (
                    showAccessMode &&
                    isOn && (
                      <SelectField
                        id={`permission-access-${item.actionCode}`}
                        label={`Who does ${item.description}`}
                        value={selected[item.actionCode]}
                        disabled={readOnly}
                        onChange={(e) => onChange({ ...selected, [item.actionCode]: e.target.value as AccessMode })}
                        options={[
                          { value: "SHARED", label: "Shared with me" },
                          { value: "HANDED_OVER", label: "Only this person" },
                        ]}
                      />
                    )
                  )}
                </div>
              );
            })}
        </fieldset>
      ))}
    </div>
  );
}
