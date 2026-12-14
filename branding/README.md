# Branding

The original logo in the repository root (`logo.svg`, `logo.png`) is the source of every app image.
`export-icons.sh` renders it into:

- `app/src/main/res/drawable-nodpi/ic_logo.png` – in-app logo (welcome screen)
- `app/src/main/res/drawable-*dpi/ic_launcher_foreground.png` – adaptive icon and splash screen (artwork inside the 66 dp safe zone)
- `app/src/main/res/drawable-*dpi/ic_launcher_monochrome.png` – themed icon and notification icon
- `app/src/main/res/drawable-nodpi/firefly_*.png` – layers of the logo for the hold button (wings, body, rays, rest)

Run it after changing the logo:

```sh
branding/export-icons.sh
```
