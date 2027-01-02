import { useEffect, useRef } from "react";
import L from "leaflet";
import "leaflet/dist/leaflet.css";
import { DEFAULT_MAP_VIEW, MAP_TILES } from "../lib/mapProvider";

export type LocationMapProps = {
  latitude: number | null;
  longitude: number | null;
  radiusMeters: number | null;
  /** Called when the person clicks the map or drops the pin. */
  onPick: (latitude: number, longitude: number) => void;
  label: string;
};

/** A drawn pin (no image files, so it works in every build and follows the theme colours). */
const PIN = L.divIcon({ className: "checkin-map-pin", html: "<span></span>", iconSize: [28, 36], iconAnchor: [14, 34] });

/**
 * The campus point on a map: click to place the pin, drag it to adjust. The circle is the real check-in
 * area, so what you see is exactly what staff are measured against.
 */
export function LocationMap({ latitude, longitude, radiusMeters, onPick, label }: LocationMapProps) {
  const host = useRef<HTMLDivElement | null>(null);
  const map = useRef<L.Map | null>(null);
  const pin = useRef<L.Marker | null>(null);
  const circle = useRef<L.Circle | null>(null);
  const pick = useRef(onPick);
  useEffect(() => { pick.current = onPick; }, [onPick]);

  // Build the map once.
  useEffect(() => {
    if (!host.current) return undefined;
    const instance = L.map(host.current, { zoomControl: true, attributionControl: true })
      .setView([DEFAULT_MAP_VIEW.latitude, DEFAULT_MAP_VIEW.longitude], DEFAULT_MAP_VIEW.zoom);
    L.tileLayer(MAP_TILES.url, { attribution: MAP_TILES.attribution, maxZoom: MAP_TILES.maxZoom }).addTo(instance);
    instance.on("click", (event: L.LeafletMouseEvent) => pick.current(event.latlng.lat, event.latlng.lng));
    map.current = instance;
    // The box can change size after first paint (layout, tabs, window): keep the tiles in step.
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(() => instance.invalidateSize());
    observer?.observe(host.current);
    return () => { observer?.disconnect(); instance.remove(); map.current = null; pin.current = null; circle.current = null; };
  }, []);

  // Keep the pin and circle in step with the form.
  useEffect(() => {
    const instance = map.current;
    if (!instance) return;
    if (latitude === null || longitude === null) {
      pin.current?.remove(); pin.current = null;
      circle.current?.remove(); circle.current = null;
      return;
    }
    const at = L.latLng(latitude, longitude);
    if (!pin.current) {
      pin.current = L.marker(at, { icon: PIN, draggable: true, keyboard: false, title: label }).addTo(instance);
      pin.current.on("dragend", () => {
        const spot = pin.current?.getLatLng();
        if (spot) pick.current(spot.lat, spot.lng);
      });
    } else if (!pin.current.getLatLng().equals(at)) {
      pin.current.setLatLng(at);
    }
    const radius = radiusMeters && radiusMeters > 0 ? radiusMeters : 1;
    if (!circle.current) {
      circle.current = L.circle(at, { radius, className: "checkin-map-circle", weight: 2 }).addTo(instance);
    } else {
      circle.current.setLatLng(at);
      circle.current.setRadius(radius);
    }
    // Show the whole circle, so the admin can judge whether the gate and buildings are inside it.
    instance.fitBounds(circle.current.getBounds(), { padding: [24, 24], maxZoom: 18, animate: false });
  }, [latitude, longitude, radiusMeters, label]);

  return <div ref={host} className="checkin-map" role="application" aria-label={label} />;
}

export default LocationMap;
