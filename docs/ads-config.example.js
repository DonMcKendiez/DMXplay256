/**
 * ExoClick Web Ad Configuration Template (dmxplay.site)
 *
 * Copy this file to `docs/ads-config.js` (gitignored) OR inject these keys at build time
 * from your hosting environment variables:
 *   - EXOCLICK_BANNER_ZONE (e.g. NEXT_PUBLIC_EXOCLICK_BANNER_ZONE)
 *   - EXOCLICK_POPUNDER_ZONE (e.g. NEXT_PUBLIC_EXOCLICK_POPUNDER_ZONE)
 *
 * NEVER commit real Zone IDs to a public repository if you prefer keeping them private.
 */
window.DMX_EXOCLICK_CONFIG = Object.assign(
  {
    bannerZoneId: "NOT_CONFIGURED",
    nativeZoneId: "NOT_CONFIGURED",
    footerZoneId: "NOT_CONFIGURED",
    popunderZoneId: "NOT_CONFIGURED",
    // Frequency cap: maximum 1 popunder/interstitial per user every 60 minutes
    popunderCooldownMinutes: 60,
    // Disable popunders automatically when set to false
    enablePopunder: true
  },
  window.DMX_EXOCLICK_CONFIG || {}
);
