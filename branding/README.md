# Branding

The original logo in the repository root (`logo.svg`, `logo.png`) is the source of the in-app images.
`export-icons.sh` renders it into:

- `app/src/main/res/drawable-nodpi/ic_logo.webp` – in-app logo (welcome and join screens)
- `app/src/main/res/drawable-nodpi/firefly_*.webp` – layers of the logo for the hold button (wings, body, rays, rest)
- `app/src/main/res/drawable-*dpi/ic_launcher_monochrome.png` – small notification icon

Run it after changing the logo:

```sh
branding/export-icons.sh
```

The launcher icon is a separate design delivered as Android resources (`mipmap-anydpi-v26/fairylight_icon.xml`, `drawable/fairylight_icon_*.xml`, `drawable-night/`, `values*/fairylight_icon_colors.xml`): light and night variants plus a monochrome layer for themed icons. It is also the splash screen icon. `google-play-icon-512.png` is the matching store listing icon.
