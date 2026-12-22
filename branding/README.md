# Branding sources

Drop the two supplied images here with these exact names:

| File | Which image | Notes |
|---|---|---|
| `logo.png` | the single red **L with Santa hat** | transparent or white background — the script keys out white automatically |
| `banner.png` | the full **LeakCode** wordmark | black field; used for the 1024×500 feature graphic |

Then from the repo root:

```bash
python3 branding/make_assets.py
```

Outputs go to `app/src/main/res/mipmap-*` and `branding/out/`.
Until these files exist the app builds with the vector placeholder in
`app/src/main/res/drawable/ic_launcher_foreground.xml`.

Palette: brand red `#E8112D`, white `#FFFFFF`, black `#0A0A0A`; revamp accents
gold `#E5B95C`, pine `#2F6B4F`, berry `#C8434B`, snow `#EEF3F8`.
