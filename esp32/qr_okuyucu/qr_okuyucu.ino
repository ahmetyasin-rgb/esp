// MH-ET LIVE Scanner v3.0 -> ESP32 -> BLE -> Telefon
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

#define SERVIS_UUID  "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
#define KARAKTER_UUID "6e400003-b5a3-f393-e0a9-e50e24dcca9e"

const int RX_PIN = 16;   // Okuyucu S-TX buraya
const int TX_PIN = 17;   // Okuyucu S-RX buraya
const long BAUD = 9600;  // Okuma bozuksa 115200 dene

BLECharacteristic *karakter;
volatile bool bagli = false;

String tampon = "";
unsigned long sonByte = 0;
String sonKod = "";
unsigned long sonKodZamani = 0;

class Baglanti : public BLEServerCallbacks {
  void onConnect(BLEServer *s) {
    bagli = true;
    Serial.println("Telefon baglandi");
  }
  void onDisconnect(BLEServer *s) {
    bagli = false;
    Serial.println("Baglanti koptu");
    BLEDevice::startAdvertising();
  }
};

void setup() {
  Serial.begin(115200);
  Serial2.begin(BAUD, SERIAL_8N1, RX_PIN, TX_PIN);

  BLEDevice::init("QR-SES");
  BLEServer *sunucu = BLEDevice::createServer();
  sunucu->setCallbacks(new Baglanti());

  BLEService *servis = sunucu->createService(SERVIS_UUID);
  karakter = servis->createCharacteristic(KARAKTER_UUID, BLECharacteristic::PROPERTY_NOTIFY);
  karakter->addDescriptor(new BLE2902());
  servis->start();

  BLEAdvertising *yayin = BLEDevice::getAdvertising();
  yayin->addServiceUUID(SERVIS_UUID);
  yayin->setScanResponse(true);
  BLEDevice::startAdvertising();
  Serial.println("Hazir. QR okutabilirsin.");
}

void gonder(String kod) {
  kod.trim();
  if (kod.length() == 0 || kod.length() > 20) return;  // BLE tek paket siniri

  // Ayni kod 3 saniye icinde tekrar okunursa yok say
  if (kod == sonKod && millis() - sonKodZamani < 3000) {
    sonKodZamani = millis();
    return;
  }
  sonKod = kod;
  sonKodZamani = millis();

  Serial.println("Okunan: " + kod);
  if (bagli) {
    karakter->setValue((uint8_t *)kod.c_str(), kod.length());
    karakter->notify();
  }
}

void loop() {
  while (Serial2.available()) {
    char c = Serial2.read();
    sonByte = millis();
    if (c == '\r' || c == '\n') {
      gonder(tampon);
      tampon = "";
    } else if (tampon.length() < 64) {
      tampon += c;
    }
  }
  // Okuyucu satir sonu gondermiyorsa: 50 ms sessizlik = kod bitti
  if (tampon.length() > 0 && millis() - sonByte > 50) {
    gonder(tampon);
    tampon = "";
  }
}
