// Fairylight website. The firefly demo moves like the app's hold button
// (app/src/main/kotlin/fairylight/sunken/dev/ui/guest/BulbButton.kt: bulbLook, wingStroke, wingFlapDegrees).

const HOLD_MILLIS = 2000;
const DOWNSTROKE = 0.35;
const LIT_MILLIS = 4000;
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

/** One wing beat over phase 0..1: a quick downstroke, then a slower upstroke (1 = up, -1 = down). */
function wingStroke(phase) {
  const p = phase - Math.floor(phase);
  return p < DOWNSTROKE
    ? Math.cos((Math.PI * p) / DOWNSTROKE)
    : -Math.cos((Math.PI * (p - DOWNSTROKE)) / (1 - DOWNSTROKE));
}

/** How far the wings swing: still at rest, a clear beat from the first touch that widens. */
const wingFlapDegrees = (progress) => (progress === 0 ? 0 : 8 + 8 * progress);

/** Most of the light comes early, so the firefly answers the touch at once. */
const eased = (p) => 0.75 * (1 - (1 - p) ** 3) + 0.25 * p;

function setUpFirefly(button) {
  button.disabled = false;
  button.setAttribute("aria-describedby", "demo-hint");
  const status = button.closest("figure")?.querySelector("[data-firefly-status]");
  const vars = ["--progress", "--lit", "--glow-size", "--flap"];
  let start = null;
  let frame = 0;
  let last = 0;
  let phase = 0;
  let amplitude = 0;
  let resetTimer = 0;

  const set = (name, value) => button.style.setProperty(name, String(value));
  const clear = () => {
    vars.forEach((name) => button.style.removeProperty(name));
    amplitude = 0;
  };

  function render(progress, now) {
    const light = eased(progress);
    set("--progress", progress);
    set("--lit", light);
    set("--glow-size", 0.7 + 0.9 * light);
    if (reducedMotion.matches) return;
    const seconds = Math.max(0, (now - last) / 1000);
    last = now;
    amplitude += (wingFlapDegrees(progress) - amplitude) * Math.min(1, seconds * 14);
    phase = (phase + seconds * (3.5 + 4 * progress)) % 1;
    set("--flap", `${(amplitude * wingStroke(phase)).toFixed(2)}deg`);
  }

  function tick(now) {
    if (start === null) return;
    const progress = Math.min(1, Math.max(0, (now - start) / HOLD_MILLIS));
    render(progress, now);
    if (progress >= 1) finish();
    else frame = requestAnimationFrame(tick);
  }

  function begin() {
    if (start !== null || button.dataset.state === "lit") return;
    clearTimeout(resetTimer);
    if (status) status.textContent = "";
    start = performance.now();
    last = start;
    button.toggleAttribute("data-holding", true);
    frame = requestAnimationFrame(tick);
  }

  function cancel() {
    if (start === null) return;
    cancelAnimationFrame(frame);
    start = null;
    button.removeAttribute("data-holding");
    clear();
  }

  function finish() {
    start = null;
    button.removeAttribute("data-holding");
    clear();
    button.dataset.state = "lit";
    if (status) status.textContent = status.dataset.done ?? "";
    resetTimer = setTimeout(() => delete button.dataset.state, LIT_MILLIS);
  }

  button.addEventListener("pointerdown", (event) => {
    if (!event.isPrimary || event.button > 0) return;
    button.setPointerCapture(event.pointerId);
    begin();
  });
  button.addEventListener("pointermove", (event) => {
    // Sliding off the firefly lets go, as in the app.
    const box = button.getBoundingClientRect();
    const inside = event.clientX >= box.left && event.clientX <= box.right && event.clientY >= box.top && event.clientY <= box.bottom;
    if (!inside) cancel();
  });
  for (const type of ["pointerup", "pointercancel", "lostpointercapture"]) button.addEventListener(type, cancel);
  button.addEventListener("contextmenu", (event) => event.preventDefault());

  // Keyboard: hold Space or Enter. Both key events are cancelled, so they never turn into a click.
  const isHoldKey = (event) => event.key === " " || event.key === "Enter";
  button.addEventListener("keydown", (event) => {
    if (!isHoldKey(event)) return;
    event.preventDefault();
    if (!event.repeat) begin();
  });
  button.addEventListener("keyup", (event) => {
    if (!isHoldKey(event)) return;
    event.preventDefault();
    cancel();
  });
  button.addEventListener("blur", cancel);

  // Screen readers and switch access can only activate (a click without a pointer): the whole hold plays for them.
  button.addEventListener("click", (event) => {
    if (event.detail === 0) begin();
  });
}

document.documentElement.toggleAttribute("data-js", true);
document.querySelectorAll("[data-firefly]").forEach(setUpFirefly);
