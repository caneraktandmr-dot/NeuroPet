# Yapılacaklar (NeuroPet Türkçe)

Son güncelleme: 2026-12-29 (`7104f8d` sonrası)

## Eklenmemiş Özellikler

- [ ] **Hazır Türkçe ses kütüphanesi (sıfır bekleme):** Sık söylenen replikleri toplu olarak `voice/tr/` klasörüne ön kayıt almak. İlk söylendiğinde oluşan `2–3 sn` üretim beklemesini ortadan kaldırır.
- [ ] **Kişilik ve özel kelime ayarları:** Neuro ve Evil'in hitap şeklini, espri dozunu, sık kullanılan Türkçe uygulama/oyun adlarına verecekleri tepkileri ve günlük (`diary`) yorumlarını kişiselleştirmek.
- [ ] **Türkçe şarkı ve çeviri altyazısı:** Mevcut şarkılar çalarken üstte Türkçe altyazı gösterme veya yeni şarkı ekleme desteği.

## Ertelenenler

- [ ] **Daha güçlü yapay zekâ beyni (`llama3.1:latest`):** Model sistemdeki Ollama'da kurulu (`4,58 GB`), ancak mevcut boş RAM (`~1006 MB`) ses sunucusu (`~1,35 GB`) ile birlikte çalıştırmak için yetersiz olduğu için şimdilik `qwen2.5:1.5b` korundu. Daha fazla RAM olduğunda yeniden değerlendirilebilir.
- [ ] **Türkçe tonlama ve aksan iyileştirmesi:** Şimdilik mevcut `source/package/tts/tr_g2p.py` hâliyle bırakıldı. İleride istenirse:
  - `tr_g2p.py` vurgu ve örnekleme sıcaklığı ince ayarı (hızlı, hafif yabancı aksan kalır)
  - `XTTS-v2` Türkçe ses klonlama (`~1,8 GB` ek model, doğal Türkçe ezgi)
  - Bulut GPU (ör. Colab) üzerinde GPT-SoVITS v2 Türkçe ince ayarı (fine-tune)

## Doğrulanacak Testler

- [ ] **`F8` mikrofon (bas-konuş) testi:** `Ear.java` dili menüden otomatik `tr` alıyor (`EarLanguage=menu`); gerçek mikrofon ile canlı Türkçe komut tanıma henüz test edilmedi.
- [ ] **Canlı Türkçe hatırlatıcı tetiklemesi:** `When.java` içine Türkçe zaman ifadeleri eklendi; gerçek bir hatırlatıcının zamanı gelince sesli Türkçe duyuru vermesi henüz canlı test edilmedi.
