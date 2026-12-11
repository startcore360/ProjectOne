/** Plain helpers for institution codes and ID patterns (kept out of component files on purpose). */

export type IdFormatKind = "student" | "staff";
export type IdFormatPreset = { value: string; label: string };

// Every preset is a valid pattern for the server (exactly one {SEQ:n} with n between 3 and 10).
export const ID_FORMAT_PRESETS: Record<IdFormatKind, IdFormatPreset[]> = {
  student: [
    { value: "{INST}-{YYYY}-{SEQ:4}", label: "Short code, year and number" },
    { value: "{YYYY}-{SEQ:4}", label: "Year and number" },
    { value: "{INST}-{SEQ:4}", label: "Short code and number" },
    { value: "{INST}-{YY}-{SEQ:5}", label: "Short code, short year and a longer number" },
  ],
  staff: [
    { value: "", label: "I will enter staff codes myself (HR)" },
    { value: "{INST}-ST-{YY}-{SEQ:4}", label: "Short code, ST, year and number" },
    { value: "ST-{SEQ:4}", label: "ST and number" },
  ],
};

/** What a pattern turns into for the first person, so people see a real ID instead of tokens. */
export function previewIdFormat(
  pattern: string,
  institutionCode: string,
  now = new Date(),
): string {
  const year = String(now.getFullYear());
  return pattern
    .replaceAll("{INST}", institutionCode || "CODE")
    .replaceAll("{YYYY}", year)
    .replaceAll("{YY}", year.slice(2))
    .replace(/\{SEQ:(\d+)\}/g, (_match, width: string) => "1".padStart(Number(width), "0"));
}

/** "Northbridge College of Engineering" -> "NCE-01". Letters and digits only, so the server's code rule always holds. */
export function suggestInstitutionCode(name: string): string {
  const words = name
    .toUpperCase()
    .replace(/[^A-Z0-9 ]/g, " ")
    .split(/\s+/)
    .filter(Boolean);
  const significant = words.filter((word) => !["OF", "THE", "AND", "FOR"].includes(word));
  let letters = significant.map((word) => word[0]).join("");
  if (letters.length < 2 && significant[0]) letters = significant[0].slice(0, 4);
  letters = letters.slice(0, 6);
  return letters.length >= 2 ? `${letters}-01` : "";
}

/** "Computer Science and Engineering" -> "CSE". Initials of the main words, letters and digits only (max 8). */
export function suggestShortCode(name: string, maxLength = 8): string {
  const words = name
    .toUpperCase()
    .replace(/[^A-Z0-9 ]/g, " ")
    .split(/\s+/)
    .filter(Boolean);
  const significant = words.filter(
    (word) => !["OF", "THE", "AND", "FOR", "IN", "&"].includes(word),
  );
  let code = significant.map((word) => word[0]).join("");
  if (code.length < 2 && significant[0]) code = significant[0].slice(0, 4);
  return code.slice(0, maxLength);
}
