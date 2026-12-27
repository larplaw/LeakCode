# Branding sources

Drop the two supplied images here with these exact names:

| File | Which image | Notes |
|---|---|---|
| `logo.png` | the single red **L with Santa hat** | transparent or white background: the script keys out white automatically |
| `banner.png` | the full **LeakCode** wordmark | black field; used for the 1024×500 feature graphic |

Then from the repo root:

```bash
python3 branding/make_assets.py
```

Outputs go to `app/src/main/res/mipmap-*` and `branding/out/`.
Until these files exist the app builds with the vector placeholder in
`app/src/main/res/drawable/ic_launcher_foreground.xml`.

The splash asset is the opaque near-black `#0A0A0A` 512px canvas with the
JetBrains Mono Bold lowercase `leakcode` wordmark (`leak` in `#E8112D`,
`code` in `#EDEDED`). The notification icon is the plain white vector at
`app/src/main/res/drawable/notification_icon.xml`; the asset script does not
generate a PNG for it.

Palette: background `#0A0A0A`, surface `#141414`, raised `#1E1E1E`,
border `#2A2A2A`, text `#EDEDED`, muted `#9A9A9A`, red `#E8112D`,
readable red `#FF5262`, success `#63B58A`, warning `#E5B95C`.
