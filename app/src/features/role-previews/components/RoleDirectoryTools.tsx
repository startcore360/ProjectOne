import { SearchBox, SelectField } from "../../../design-system/components";

export interface RoleDirectoryToolsProps {
  query: string;
  onQueryChange: (query: string) => void;
  level: string;
  onLevelChange: (level: string) => void;
}

const LEVELS = ["All", "Platform", "Tenant", "University", "College", "School", "External"];

export function RoleDirectoryTools({ query, onQueryChange, level, onLevelChange }: RoleDirectoryToolsProps) {
  return (
    <div className="role-directory-tools">
      <SearchBox value={query} onChange={onQueryChange} placeholder="Search role or role code" />
      <SelectField
        id="role-level-filter"
        label="Organisation level"
        value={level}
        onChange={(event) => onLevelChange(event.target.value)}
        options={LEVELS.map((item) => ({ value: item, label: item }))}
      />
    </div>
  );
}
