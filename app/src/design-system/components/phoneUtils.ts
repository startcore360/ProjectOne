/** A country the mobile field can use: dial code, allowed length of the number after the code, and an optional starting-digit rule. */
export interface PhoneCountry {
  iso: string;
  name: string;
  dial: string;
  min: number;
  max: number;
  /** The number after the country code must match this, when given. */
  start?: RegExp;
  example: string;
}

export const DEFAULT_COUNTRY = "IN";

export const PHONE_COUNTRIES: PhoneCountry[] = [
  { iso: "IN", name: "India", dial: "91", min: 10, max: 10, start: /^[6-9]/, example: "9876543210" },
  { iso: "US", name: "United States / Canada", dial: "1", min: 10, max: 10, start: /^[2-9]/, example: "4155552671" },
  { iso: "GB", name: "United Kingdom", dial: "44", min: 10, max: 10, start: /^[1-9]/, example: "7911123456" },
  { iso: "AE", name: "United Arab Emirates", dial: "971", min: 9, max: 9, start: /^[2-9]/, example: "501234567" },
  { iso: "SA", name: "Saudi Arabia", dial: "966", min: 9, max: 9, start: /^[1-9]/, example: "512345678" },
  { iso: "QA", name: "Qatar", dial: "974", min: 8, max: 8, example: "33123456" },
  { iso: "KW", name: "Kuwait", dial: "965", min: 8, max: 8, example: "50012345" },
  { iso: "OM", name: "Oman", dial: "968", min: 8, max: 8, example: "92123456" },
  { iso: "BH", name: "Bahrain", dial: "973", min: 8, max: 8, example: "36001234" },
  { iso: "SG", name: "Singapore", dial: "65", min: 8, max: 8, start: /^[3689]/, example: "81234567" },
  { iso: "MY", name: "Malaysia", dial: "60", min: 9, max: 10, start: /^1/, example: "123456789" },
  { iso: "AU", name: "Australia", dial: "61", min: 9, max: 9, start: /^[2-478]/, example: "412345678" },
  { iso: "NZ", name: "New Zealand", dial: "64", min: 8, max: 10, example: "211234567" },
  { iso: "NP", name: "Nepal", dial: "977", min: 10, max: 10, start: /^9/, example: "9841234567" },
  { iso: "LK", name: "Sri Lanka", dial: "94", min: 9, max: 9, start: /^7/, example: "712345678" },
  { iso: "BD", name: "Bangladesh", dial: "880", min: 10, max: 10, start: /^1/, example: "1712345678" },
  { iso: "PK", name: "Pakistan", dial: "92", min: 10, max: 10, start: /^3/, example: "3012345678" },
  { iso: "DE", name: "Germany", dial: "49", min: 10, max: 11, example: "15123456789" },
  { iso: "FR", name: "France", dial: "33", min: 9, max: 9, start: /^[1-9]/, example: "612345678" },
  { iso: "ZA", name: "South Africa", dial: "27", min: 9, max: 9, example: "821234567" },
  { iso: "NG", name: "Nigeria", dial: "234", min: 10, max: 10, example: "8012345678" },
  { iso: "KE", name: "Kenya", dial: "254", min: 9, max: 9, example: "712345678" },
];

const BY_ISO = new Map(PHONE_COUNTRIES.map((country) => [country.iso, country]));
const REQUIRED_TEXT = "Mobile number is required.";

export function countryByIso(iso: string): PhoneCountry {
  return BY_ISO.get(iso) ?? BY_ISO.get(DEFAULT_COUNTRY)!;
}

/** Splits "+919876543210" into its country and the rest. A value with no "+" is read as a number in the default country. */
export function splitPhone(value: string, fallbackIso = DEFAULT_COUNTRY): { iso: string; national: string; known: boolean } {
  const trimmed = (value ?? "").replace(/[\s()-]/g, "");
  if (!trimmed.startsWith("+")) return { iso: fallbackIso, national: trimmed.replace(/\D/g, ""), known: true };
  const digits = trimmed.slice(1).replace(/\D/g, "");
  const match = [...PHONE_COUNTRIES]
    .sort((a, b) => b.dial.length - a.dial.length)
    .find((country) => digits.startsWith(country.dial));
  if (!match) return { iso: fallbackIso, national: digits, known: false };
  return { iso: match.iso, national: digits.slice(match.dial.length), known: true };
}

export function joinPhone(iso: string, national: string): string {
  const digits = national.replace(/\D/g, "");
  return digits ? `+${countryByIso(iso).dial}${digits}` : "";
}

/** True when nothing but a country code (or nothing at all) has been typed, so an optional number counts as empty. */
export function isPhoneBlank(value: string | null | undefined): boolean {
  const trimmed = (value ?? "").trim();
  if (!trimmed || trimmed === "+") return true;
  const split = splitPhone(trimmed);
  return split.known && !split.national;
}

/** Checks a number for its country: right length, right first digit, digits only. Returns a message or null. */
export function validatePhoneNumber(value: string, required = false, iso?: string): string | null {
  const trimmed = (value ?? "").trim();
  if (!trimmed || trimmed === "+") return required ? REQUIRED_TEXT : null;
  const split = splitPhone(trimmed, iso ?? DEFAULT_COUNTRY);
  if (/[^\d+\s()-]/.test(trimmed)) return "Use digits only in the mobile number.";
  if (!split.known) {
    const generic = /^\+[1-9]\d{7,14}$/.test(trimmed.replace(/[\s()-]/g, ""));
    return generic ? null : "Enter a valid mobile number with its country code.";
  }
  const country = countryByIso(split.iso);
  if (!split.national) return required ? `Enter the ${country.name} mobile number.` : null; // only "+91" typed: an optional number is empty
  if (split.national.length < country.min || split.national.length > country.max) {
    const length = country.min === country.max ? `${country.min} digits` : `${country.min} to ${country.max} digits`;
    return `A mobile number for ${country.name} has ${length}, for example ${country.example}.`;
  }
  if (country.start && !country.start.test(split.national)) {
    return `This does not look like a mobile number for ${country.name}, for example ${country.example}.`;
  }
  return null;
}
