# Manuel Deploy (Oracle VM, 129.80.191.21)

VM kendi git checkout'unu çekip yeniden build eder, bu yüzden önce kodu push et.

## 1. Push
```powershell
cd D:\android-projeler\yukle-next
git add . ; git commit -m "mesaj" ; git push
```

## 2. SSH anahtarı (ilk seferde bir kez)
Windows, herkese açık izinli anahtarı reddeder; sadece senin okuyabildiğin bir kopya gerekir.
`.\trigger-deploy.ps1` bunu ve 3. adımı otomatik yapar. Elle:
```powershell
$dest = "$env:USERPROFILE\.ssh\oracle_key"
Copy-Item "D:\android-projeler\yukle-next\oracle\private\ssh-key-2026-09-10.key" $dest -Force
icacls $dest /reset
icacls $dest /inheritance:r
icacls $dest /grant:r "$($env:USERNAME):(R)"
```

## 3. Deploy (~3-4 dk)
```powershell
ssh -i $env:USERPROFILE\.ssh\oracle_key ubuntu@129.80.191.21 "cd /opt/loadly/app && bash deploy/deploy.sh"
```
`deploy.sh` sırayla: `git pull --ff-only` → `npm ci` → eski fetch cache'i sil → `npm run build` →
`public/`, static ve `.env.production.local` dosyalarını `.next/standalone` içine kopyala →
`pm2 startOrReload` → `pm2 save`. Son satır `==> done` olmalı.

## 4. Kontrol
- Siteyi tarayıcıda aç, değişikliği gör (`https://loadlyapp.com/` 200 dönmeli).
- Blog içeriği değiştiyse Supabase fetch cache'i yüzünden 1 saate kadar eski görünebilir, kendiliğinden düzelir.
- Hata varsa VM'de: `pm2 logs loadly`.
