# Branding

`generate.mjs` is the single source of the logo geometry. It writes:

- `branding/logo.svg` and `/logo.svg` – vector master
- `app/src/main/res/drawable/ic_logo.xml` – in-app logo
- `app/src/main/res/drawable/ic_launcher_foreground.xml` – adaptive icon foreground (inside the 66 dp safe zone)
- `app/src/main/res/drawable/ic_launcher_monochrome.xml` – themed-icon layer

Regenerate everything after changing the geometry:

```sh
node branding/generate.mjs
nix run nixpkgs#librsvg -- -w 1254 -h 1254 branding/logo.svg -o logo.png
```
