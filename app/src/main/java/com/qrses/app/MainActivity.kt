package com.qrses.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.text.InputType
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.UUID

@SuppressLint("MissingPermission") // izinler baglan() icinde kontrol ediliyor
class MainActivity : Activity() {

    private val servisId = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    private val karakterId = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    private val cccdId = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private lateinit var durum: TextView
    private lateinit var numara: EditText
    private lateinit var kayitButonu: Button
    private lateinit var liste: LinearLayout

    private val el = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var tariyor = false

    private var kaydedici: MediaRecorder? = null
    private var kayitNo = ""
    private var calar: MediaPlayer? = null

    private val adaptor by lazy { getSystemService(BluetoothManager::class.java).adapter }

    // ---------- Arayuz ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        durum = TextView(this).apply { text = "Bağlı değil"; textSize = 18f }
        numara = EditText(this).apply {
            hint = "Numara (örn. 1534)"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        kayitButonu = Button(this).apply {
            text = "Kaydı başlat"
            setOnClickListener { if (kaydedici == null) kayitIste() else kayitBitir() }
        }
        liste = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        kok.addView(Button(this).apply {
            text = "ESP32'ye bağlan"
            setOnClickListener { baglan() }
        })
        kok.addView(durum)
        kok.addView(numara)
        kok.addView(kayitButonu)
        kok.addView(liste)
        setContentView(ScrollView(this).apply { addView(kok) })
        listele()
    }

    override fun onStop() {
        super.onStop()
        if (kaydedici != null) kayitBitir()
    }

    override fun onDestroy() {
        el.removeCallbacksAndMessages(null)
        taramayiDurdur()
        gatt?.close()
        calar?.release()
        super.onDestroy()
    }

    private fun mesaj(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    // ---------- Izinler ----------
    private fun izinVar(vararg izinler: String) =
        izinler.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun bleIzinleri() =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    override fun onRequestPermissionsResult(kod: Int, izinler: Array<out String>, sonuc: IntArray) {
        if (sonuc.isEmpty() || sonuc.any { it != PackageManager.PERMISSION_GRANTED }) {
            mesaj("İzin verilmedi. Ayarlar > Uygulamalar > QR Ses > İzinler")
            return
        }
        if (kod == 1) baglan() else kayitIste()
    }

    // ---------- Kayit ve calma ----------
    private fun dosya(no: String) = File(filesDir, "$no.m4a")
    private fun gecici() = File(cacheDir, "kayit.m4a")

    private fun kayitIste() {
        if (!izinVar(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
            return
        }
        val no = numara.text.toString().trim()
        if (no.isEmpty() || no.length > 20 || !no.all { it in '0'..'9' }) {
            mesaj("Geçerli bir numara yaz")
            return
        }
        if (dosya(no).exists()) {
            AlertDialog.Builder(this)
                .setMessage("$no zaten var, üzerine yazılsın mı?")
                .setPositiveButton("Evet") { _, _ -> kayitBaslat(no) }
                .setNegativeButton("Hayır", null)
                .show()
        } else kayitBaslat(no)
    }

    private fun kayitBaslat(no: String) {
        calar?.release()
        calar = null
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128000)
            r.setOutputFile(gecici().absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            mesaj("Kayıt başlatılamadı: ${e.message}")
            return
        }
        kaydedici = r
        kayitNo = no
        kayitButonu.text = "Durdur ve kaydet ($no)"
    }

    private fun kayitBitir() {
        val r = kaydedici ?: return
        kaydedici = null
        try {
            r.stop()
            gecici().copyTo(dosya(kayitNo), overwrite = true)
            numara.text.clear()
        } catch (e: Exception) {
            mesaj("Kayıt çok kısa veya kaydedilemedi")
        } finally {
            r.release()
            gecici().delete()
        }
        kayitButonu.text = "Kaydı başlat"
        listele()
    }

    private fun cal(no: String) {
        if (kaydedici != null) return // kayit sirasinda calma
        val f = dosya(no)
        if (!f.exists()) {
            durum.text = "$no için kayıt yok"
            return
        }
        calar?.release()
        calar = null
        try {
            calar = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                prepare()
                start()
            }
            durum.text = "$no çalıyor"
        } catch (e: Exception) {
            mesaj("Ses çalınamadı: ${e.message}")
        }
    }

    private fun listele() {
        liste.removeAllViews()
        val numaralar = filesDir.listFiles { f -> f.extension == "m4a" }
            ?.map { it.nameWithoutExtension }?.sorted() ?: emptyList()
        for (no in numaralar) {
            val satir = LinearLayout(this)
            satir.addView(
                TextView(this).apply { text = no; textSize = 20f },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            satir.addView(Button(this).apply { text = "Çal"; setOnClickListener { cal(no) } })
            satir.addView(Button(this).apply {
                text = "Sil"
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("$no silinsin mi?")
                        .setPositiveButton("Sil") { _, _ -> dosya(no).delete(); listele() }
                        .setNegativeButton("Vazgeç", null)
                        .show()
                }
            })
            liste.addView(satir)
        }
    }

    // ---------- Bluetooth ----------
    private fun baglan() {
        if (!izinVar(*bleIzinleri())) {
            requestPermissions(bleIzinleri(), 1)
            return
        }
        if (adaptor?.isEnabled != true) {
            durum.text = "Önce Bluetooth'u aç"
            return
        }
        if (tariyor || gatt != null) return
        val tarayici = adaptor.bluetoothLeScanner ?: return
        val filtre = ScanFilter.Builder().setServiceUuid(ParcelUuid(servisId)).build()
        val ayar = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        tariyor = true
        durum.text = "ESP32 aranıyor..."
        tarayici.startScan(listOf(filtre), ayar, tarama)
        el.postDelayed(zamanAsimi, 15000)
    }

    private val zamanAsimi = Runnable {
        taramayiDurdur()
        durum.text = "ESP32 bulunamadı (Android 11 ve altında Konum açık olmalı)"
    }

    private fun taramayiDurdur() {
        el.removeCallbacks(zamanAsimi)
        if (!tariyor) return
        tariyor = false
        adaptor?.bluetoothLeScanner?.stopScan(tarama)
    }

    private val tarama = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!tariyor) return
            taramayiDurdur()
            durum.text = "Bağlanıyor..."
            gatt = result.device.connectGatt(
                this@MainActivity, false, geri, android.bluetooth.BluetoothDevice.TRANSPORT_LE
            )
        }

        override fun onScanFailed(errorCode: Int) {
            taramayiDurdur()
            durum.text = "Tarama hatası: $errorCode"
        }
    }

    private val geri = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    gatt = null
                    durum.text = "Bağlantı koptu, tekrar deneniyor..."
                    el.postDelayed({ baglan() }, 3000)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val k = g.getService(servisId)?.getCharacteristic(karakterId)
            val d = k?.getDescriptor(cccdId)
            if (k == null || d == null) {
                g.disconnect()
                return
            }
            g.setCharacteristicNotification(k, true)
            @Suppress("DEPRECATION")
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(d)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            runOnUiThread {
                durum.text = if (status == BluetoothGatt.GATT_SUCCESS) "Bağlandı, QR okut"
                else "Bildirim açılamadı: $status"
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val kod = String(c.value).trim()
            if (kod.isNotEmpty() && kod.all { it in '0'..'9' }) runOnUiThread { cal(kod) }
        }
    }
}
