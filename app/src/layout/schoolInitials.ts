// Initials for a school with no uploaded logo, e.g. "Green Valley School" -> "GV".
export function schoolInitials(name: string): string {
  return (
    name
      .split(/\s+/)
      .filter((word) => /^[\p{L}\p{N}]/u.test(word))
      .slice(0, 2)
      .map((word) => word[0]?.toUpperCase())
      .join("") || "?"
  );
}
