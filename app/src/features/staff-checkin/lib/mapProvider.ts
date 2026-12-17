/**
 * The ONE place that knows which map service is used: map pictures, place search and "what is at this
 * point". Today it is OpenStreetMap (free, no key). To move to Google Maps, Mappls or Ola Maps, change this
 * file only; the page and the map component use just the three exports below.
 *
 * OpenStreetMap's free servers ask for light use: search only when the person presses Enter or Search
 * (never while typing), one request at a time, and the credit line must stay visible on the map.
 * Only the typed words or the pin's coordinates are sent. Nothing about the school or any person is.
 */
export type Place = { label: string; latitude: number; longitude: number };

export const MAP_TILES = {
  url: "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
  attribution: "© OpenStreetMap contributors",
  maxZoom: 19,
} as const;

/** Where the map opens when nothing is saved yet: the middle of India. */
export const DEFAULT_MAP_VIEW = { latitude: 20.5937, longitude: 78.9629, zoom: 5 } as const;

const SEARCH_URL = "https://nominatim.openstreetmap.org/search";
const REVERSE_URL = "https://nominatim.openstreetmap.org/reverse";
const MAX_LABEL = 500;

type RawPlace = { display_name?: string; lat?: string; lon?: string };

async function getJson<T>(url: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(url, { signal, headers: { Accept: "application/json" } });
  if (!response.ok) throw new Error(`Map service answered ${response.status}`);
  return (await response.json()) as T;
}

function toPlace(raw: RawPlace): Place | null {
  const latitude = Number(raw.lat);
  const longitude = Number(raw.lon);
  if (!raw.display_name || !Number.isFinite(latitude) || !Number.isFinite(longitude)) return null;
  return { label: raw.display_name.slice(0, MAX_LABEL), latitude, longitude };
}

/** Places that match the words typed, best first. Empty text gives no results and no request. */
export async function searchPlaces(query: string, signal?: AbortSignal): Promise<Place[]> {
  const text = query.trim();
  if (text.length < 3) return [];
  const url = `${SEARCH_URL}?format=jsonv2&limit=5&accept-language=en&q=${encodeURIComponent(text)}`;
  const rows = await getJson<RawPlace[]>(url, signal);
  return rows.map(toPlace).filter((place): place is Place => place !== null);
}

/** A readable address for a point, or null when the service has none (for example in open sea). */
export async function describePoint(latitude: number, longitude: number, signal?: AbortSignal): Promise<string | null> {
  const url = `${REVERSE_URL}?format=jsonv2&zoom=18&accept-language=en&lat=${latitude}&lon=${longitude}`;
  const raw = await getJson<RawPlace>(url, signal);
  return raw.display_name ? raw.display_name.slice(0, MAX_LABEL) : null;
}
