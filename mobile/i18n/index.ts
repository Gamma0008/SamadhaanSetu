// Mobile i18n prep (spec only, not built): same keys as frontend/messages.
// Runtime: expo-localization 15.0 + i18next 23.10 (pinned on install).
// Switcher lives in the Settings screen and persists via AsyncStorage.
import i18next from "i18next";
import en from "./en.json";
import hi from "./hi.json";
import bn from "./bn.json";

export const LOCALES = ["en", "hi", "bn"] as const;
export type Locale = (typeof LOCALES)[number];

i18next.init({
  resources: {
    en: { translation: en },
    hi: { translation: hi },
    bn: { translation: bn },
  },
  lng: "en",
  fallbackLng: "en",
});

export default i18next;
