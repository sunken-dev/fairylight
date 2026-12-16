// Pages with one address for every phone (the event code /e, the 404 page) show the phone's language.
// Runs before the page is drawn, so German phones never see English first.
const root = document.documentElement;
if (navigator.language && navigator.language.toLowerCase().startsWith("de")) {
  root.lang = "de";
  if (root.dataset.titleDe) document.title = root.dataset.titleDe;
}
