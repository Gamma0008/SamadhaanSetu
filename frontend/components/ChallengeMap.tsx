"use client";

import "leaflet/dist/leaflet.css";
import { CircleMarker, MapContainer, Popup, TileLayer, useMapEvents } from "react-leaflet";

interface Props {
  lat: number;
  lon: number;
  district: string | null;
  onPick?: (lat: number, lon: number) => void;
}

function ClickCatcher({ onPick }: { onPick?: (lat: number, lon: number) => void }) {
  useMapEvents({
    click(e) {
      onPick?.(e.latlng.lat, e.latlng.lng);
    },
  });
  return null;
}

export default function ChallengeMap({ lat, lon, district, onPick }: Props) {
  return (
    <MapContainer
      center={[lat, lon]}
      zoom={13}
      scrollWheelZoom={false}
      style={{ height: "16rem", width: "100%" }}
    >
      <TileLayer
        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
      />
      <ClickCatcher onPick={onPick} />
      <CircleMarker center={[lat, lon]} radius={8} pathOptions={{ color: "#111827" }}>
        <Popup>{district ?? "Challenge site"}</Popup>
      </CircleMarker>
    </MapContainer>
  );
}
