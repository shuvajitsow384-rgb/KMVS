/**
 * Lightweight Leaflet map controller for #locationMapCanvas.
 * Initializes a Leaflet map centered on user coordinates with a single draggable marker,
 * and keeps the hidden coordinates input (#coLocationCoordsInput) synced on drag, tap, or clear.
 */

const DEFAULT_ZOOM = 16;

function isValidCoords(lat, lng) {
  return (
    typeof lat === "number" &&
    typeof lng === "number" &&
    Number.isFinite(lat) &&
    Number.isFinite(lng) &&
    lat >= -90 &&
    lat <= 90 &&
    lng >= -180 &&
    lng <= 180
  );
}

export function createLocationMapController({
  containerId = "locationMapCanvas",
  coordsInputId = "coLocationCoordsInput",
  onPinMoved,
  onError
} = {}) {
  let map = null;
  let marker = null;
  let originLat = null;
  let originLng = null;
  let currentLat = null;
  let currentLng = null;
  let rafId = null;
  let resizeTimer = null;

  function syncHiddenInput(lat, lng) {
    const input = document.getElementById(coordsInputId);
    if (!input) return;
    input.value = isValidCoords(lat, lng) ? `${lat.toFixed(6)},${lng.toFixed(6)}` : "";
  }

  function applyUpdatedCoords(nextLat, nextLng) {
    if (!isValidCoords(nextLat, nextLng)) return;
    currentLat = nextLat;
    currentLng = nextLng;
    syncHiddenInput(nextLat, nextLng);
    if (typeof onPinMoved === "function") onPinMoved(nextLat, nextLng);
  }

  function ensureMap(lat, lng) {
    const L = window.L;
    if (!L || typeof L.map !== "function") {
      return { ok: false, error: new Error("Leaflet library (window.L) did not load.") };
    }
    const el = document.getElementById(containerId);
    if (!el) {
      return { ok: false, error: new Error(`Map container #${containerId} not found.`) };
    }

    if (!map) {
      map = L.map(el, {
        center: [lat, lng],
        zoom: DEFAULT_ZOOM,
        zoomControl: true,
        attributionControl: true
      });

      L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
        maxZoom: 19,
        attribution: "© OpenStreetMap"
      }).addTo(map);

      const pinIcon = L.divIcon({
        className: "kmvs-pin-icon",
        html: '<span class="kmvs-pin-dot"></span>',
        iconSize: [24, 24],
        iconAnchor: [12, 12]
      });

      marker = L.marker([lat, lng], {
        draggable: true,
        autoPan: true,
        icon: pinIcon
      }).addTo(map);

      marker.on("drag", () => {
        try {
          const pos = marker.getLatLng();
          syncHiddenInput(Number(pos.lat), Number(pos.lng));
        } catch {
          /* handled on dragend */
        }
      });

      marker.on("dragend", () => {
        try {
          const pos = marker.getLatLng();
          applyUpdatedCoords(Number(pos.lat), Number(pos.lng));
        } catch (err) {
          if (typeof onError === "function") onError(err);
        }
      });

      map.on("click", (e) => {
        try {
          const nextLat = Number(e?.latlng?.lat);
          const nextLng = Number(e?.latlng?.lng);
          if (!isValidCoords(nextLat, nextLng)) return;
          marker.setLatLng([nextLat, nextLng]);
          applyUpdatedCoords(nextLat, nextLng);
        } catch (err) {
          if (typeof onError === "function") onError(err);
        }
      });
    }

    return { ok: true, error: null };
  }

  function invalidateAndCenter(shouldCenter, animate = false) {
    if (!map) return;
    try {
      map.invalidateSize({ animate: false });
      if (shouldCenter && isValidCoords(currentLat, currentLng)) {
        map.setView([currentLat, currentLng], Math.max(map.getZoom() || DEFAULT_ZOOM, DEFAULT_ZOOM), { animate });
      }
    } catch {
      /* ignore layout timing issues */
    }
  }

  function scheduleLayoutSync(shouldCenter, animate = false) {
    if (rafId !== null) cancelAnimationFrame(rafId);
    clearTimeout(resizeTimer);
    rafId = requestAnimationFrame(() => {
      rafId = null;
      invalidateAndCenter(shouldCenter, animate);
    });
    resizeTimer = setTimeout(() => {
      invalidateAndCenter(shouldCenter, false);
    }, 120);
  }

  function show(lat, lng, shouldCenter = true) {
    if (!isValidCoords(lat, lng)) {
      return { ok: false, error: new Error(`Invalid coordinates: ${lat}, ${lng}`) };
    }
    if (shouldCenter && !isValidCoords(originLat, originLng)) {
      originLat = lat;
      originLng = lng;
    }
    currentLat = lat;
    currentLng = lng;
    syncHiddenInput(lat, lng);

    const init = ensureMap(lat, lng);
    if (!init.ok) return init;

    marker.setLatLng([lat, lng]);
    if (shouldCenter) {
      map.setView([lat, lng], Math.max(map.getZoom() || DEFAULT_ZOOM, DEFAULT_ZOOM), { animate: false });
    }
    scheduleLayoutSync(shouldCenter, false);
    return { ok: true, error: null };
  }

  function setOrigin(lat, lng) {
    if (!isValidCoords(lat, lng)) return;
    originLat = lat;
    originLng = lng;
  }

  function recenter(lat = originLat, lng = originLng) {
    if (!isValidCoords(lat, lng)) return null;
    currentLat = lat;
    currentLng = lng;
    syncHiddenInput(lat, lng);
    if (marker) marker.setLatLng([lat, lng]);
    if (map) map.setView([lat, lng], DEFAULT_ZOOM, { animate: true });
    scheduleLayoutSync(true, false);
    return { lat, lng };
  }

  function clear() {
    if (rafId !== null) {
      cancelAnimationFrame(rafId);
      rafId = null;
    }
    clearTimeout(resizeTimer);
    originLat = null;
    originLng = null;
    currentLat = null;
    currentLng = null;
    syncHiddenInput(null, null);
  }

  return { show, setOrigin, recenter, clear };
}

export function initLocationMap(lat, lng, options = {}) {
  const controller = createLocationMapController(options);
  controller.show(lat, lng, true);
  return controller;
}
