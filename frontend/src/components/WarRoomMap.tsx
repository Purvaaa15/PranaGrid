import React, { useEffect, useRef } from "react";
import L from "leaflet";
import "leaflet/dist/leaflet.css";
import type { ActiveCase } from "../types";

export const WarRoomMap: React.FC<{ activeCase: ActiveCase }> = ({ activeCase }) => {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layerRef = useRef<L.LayerGroup | null>(null);

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;
    const map = L.map(containerRef.current, { zoomControl: true }).setView(
      [activeCase.lat, activeCase.lon],
      12
    );
    L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
      attribution: "&copy; OpenStreetMap contributors (simulated route)",
      maxZoom: 18,
    }).addTo(map);
    layerRef.current = L.layerGroup().addTo(map);
    mapRef.current = map;

    return () => {
      map.remove();
      mapRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (!mapRef.current || !layerRef.current) return;
    const group = layerRef.current;
    group.clearLayers();

    const isBreach = activeCase.storageCompliance === "EXCURSION_ACTIVE";
    const ambColor = isBreach ? "#ef4444" : "#10b981";

    L.circleMarker([activeCase.lat, activeCase.lon], {
      radius: 9,
      color: ambColor,
      fillColor: ambColor,
      fillOpacity: 0.9,
      weight: 3,
    })
      .bindPopup(
        `<strong>${activeCase.ambulanceId}</strong><br/>${activeCase.productType} • ${activeCase.temperatureC}°C<br/>ETA: ${activeCase.etaMinutes} min`
      )
      .addTo(group);

    L.circleMarker([activeCase.destLat, activeCase.destLon], {
      radius: 8,
      color: "#38bdf8",
      fillColor: "#0284c7",
      fillOpacity: 0.9,
      weight: 2,
    })
      .bindPopup(`<strong>Destination</strong><br/>${activeCase.destinationHospital}`)
      .addTo(group);

    L.polyline(
      [
        [activeCase.lat, activeCase.lon],
        [activeCase.destLat, activeCase.destLon],
      ],
      { color: ambColor, weight: 4, dashArray: isBreach ? "8 6" : undefined }
    ).addTo(group);

    mapRef.current.fitBounds(
      L.latLngBounds([
        [activeCase.lat, activeCase.lon],
        [activeCase.destLat, activeCase.destLon],
      ]).pad(0.35)
    );
  }, [activeCase]);

  return <div ref={containerRef} className="w-full h-80 lg:h-[420px] rounded-xl border border-slate-800" />;
};
