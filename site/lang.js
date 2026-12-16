// The event-code page (/e) has one address for every phone, printed in its QR code: it shows the
// phone's language. Runs before the page is drawn, so German phones never see English first.
if (navigator.language && navigator.language.toLowerCase().startsWith("de")) {
  document.documentElement.lang = "de";
  document.title = "Fairylight – Veranstaltungscode";
}
