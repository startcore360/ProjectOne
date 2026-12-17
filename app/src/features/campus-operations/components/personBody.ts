/** Turns a PersonPicker value ("student:<id>" or "user:<id>") into the request field the server expects. */
export function personBody<K extends string, S extends string>(value: string, userKey: K, studentKey: S) {
  const [kind, id] = value.split(":");
  return (kind === "student" ? { [studentKey]: id } : { [userKey]: id }) as Partial<Record<K | S, string>>;
}
