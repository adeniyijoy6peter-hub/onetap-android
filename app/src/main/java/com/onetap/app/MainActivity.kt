package com.onetap.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {

    private lateinit var client: ConnectionsClient
    private lateinit var nameInput: EditText
    private lateinit var codeInput: EditText
    private lateinit var statusText: TextView
    private lateinit var bigCode: TextView
    private lateinit var nearbyList: LinearLayout
    private lateinit var sendBtn: Button

    private val serviceId = "com.onetap.app"
    private val strategy = Strategy.P2P_POINT_TO_POINT
    private var isCreator = false
    private var myCode = ""
    private var connectedEndpoint: String? = null
    private var pendingFileName = "onetap-file"
    private val foundEndpoints = mutableMapOf<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = Nearby.getConnectionsClient(this)
        buildUi()
        requestNeededPermissions()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeButton(text: String, color: Int): Button {
        val b = Button(this)
        b.text = text
        b.setBackgroundColor(color)
        b.setTextColor(0xFFFFFFFF.toInt())
        b.textSize = 16f
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        )
        params.topMargin = dp(10)
        b.layoutParams = params
        return b
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(24), dp(20), dp(24))

        val title = TextView(this)
        title.text = "⚡ OneTap Offline"
        title.textSize = 30f
        title.setTypeface(null, android.graphics.Typeface.BOLD)
        root.addView(title)

        val sub = TextView(this)
        sub.text = "Phone-to-phone. No internet, no camera."
        sub.textSize = 15f
        root.addView(sub)

        nameInput = EditText(this)
        nameInput.hint = "Your name, e.g. Tunde"
        val prefs = getSharedPreferences("onetap", MODE_PRIVATE)
        nameInput.setText(prefs.getString("name", ""))
        root.addView(nameInput)

        bigCode = TextView(this)
        bigCode.text = ""
        bigCode.textSize = 54f
        bigCode.gravity = android.view.Gravity.CENTER
        bigCode.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        bigCode.setTextColor(0xFFFF00FF.toInt())
        bigCode.setBackgroundColor(0xFF000000.toInt())
        bigCode.setPadding(dp(8), dp(8), dp(8), dp(8))
        root.addView(bigCode)

        val createBtn = makeButton("1. Create Offline Connection", 0xFF16A34A.toInt())
        createBtn.setOnClickListener { startAdvertising() }
        root.addView(createBtn)

        val joinBtn = makeButton("2. Join Offline (Find Nearby)", 0xFF0F766E.toInt())
        joinBtn.setOnClickListener { startDiscovery() }
        root.addView(joinBtn)

        codeInput = EditText(this)
        codeInput.hint = "Or type code, e.g. K7PX, then tap the person"
        codeInput.filters = arrayOf(android.text.InputFilter.AllCaps(),
            android.text.InputFilter.LengthFilter(4))
        root.addView(codeInput)

        val nearbyTitle = TextView(this)
        nearbyTitle.text = "Nearby people:"
        nearbyTitle.textSize = 17f
        nearbyTitle.setTypeface(null, android.graphics.Typeface.BOLD)
        nearbyTitle.setPadding(0, dp(16), 0, 0)
        root.addView(nearbyTitle)

        nearbyList = LinearLayout(this)
        nearbyList.orientation = LinearLayout.VERTICAL
        root.addView(nearbyList)

        sendBtn = makeButton("📁 Send File", 0xFF2563EB.toInt())
        sendBtn.isEnabled = false
        sendBtn.setOnClickListener { pickFile() }
        root.addView(sendBtn)

        val disconnectBtn = makeButton("Disconnect", 0xFFDC2626.toInt())
        disconnectBtn.setOnClickListener { disconnectAll() }
        root.addView(disconnectBtn)

        statusText = TextView(this)
        statusText.text = "Create or join to start."
        statusText.textSize = 16f
        statusText.setPadding(0, dp(16), 0, 0)
        root.addView(statusText)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun setStatus(msg: String) {
        runOnUiThread { statusText.text = msg }
    }

    private fun myName(): String {
        val name = nameInput.text.toString().trim()
        val finalName = if (name.isEmpty()) Build.MODEL else name
        getSharedPreferences("onetap", MODE_PRIVATE).edit()
            .putString("name", finalName).apply()
        return finalName
    }

    private fun generateCode(): String {
        val chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        return (1..4).map { chars.random() }.joinToString("")
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            perms.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = perms.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 100)
        }
    }

    private val connectionCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            if (isCreator) {
                runOnUiThread {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Connection request")
                        .setMessage(info.endpointName + " wan connect. Accept?")
                        .setPositiveButton("Accept") { _, _ ->
                            client.acceptConnection(endpointId, payloadCallback)
                            setStatus("Accepting " + info.endpointName + "...")
                        }
                        .setNegativeButton("Reject") { _, _ ->
                            client.rejectConnection(endpointId)
                        }
                        .show()
                }
            } else {
                client.acceptConnection(endpointId, payloadCallback)
                setStatus("Connecting to " + info.endpointName + "...")
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                connectedEndpoint = endpointId
                client.stopAdvertising()
                client.stopDiscovery()
                runOnUiThread { sendBtn.isEnabled = true }
                setStatus("✅ Connected offline! Send file now.")
                Toast.makeText(this@MainActivity, "Connected!", Toast.LENGTH_SHORT).show()
            } else {
                setStatus("Connection fail: " + result.status.statusMessage)
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (connectedEndpoint == endpointId) connectedEndpoint = null
            runOnUiThread { sendBtn.isEnabled = false }
            setStatus("Disconnected.")
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val msg = String(payload.asBytes() ?: ByteArray(0))
                    if (msg.startsWith("NAME:")) {
                        pendingFileName = msg.removePrefix("NAME:")
                        setStatus("Receiving $pendingFileName...")
                    }
                }
                Payload.Type.FILE -> {
                    val received = payload.asFile()?.asJavaFile()
                    if (received != null) {
                        val dir = File(getExternalFilesDir(null), "OneTap")
                        dir.mkdirs()
                        var dest = File(dir, pendingFileName)
                        var count = 1
                        while (dest.exists()) {
                            dest = File(dir, "($count) $pendingFileName")
                            count++
                        }
                        received.copyTo(dest, overwrite = true)
                        received.delete()
                        setStatus("✅ Received: ${dest.name}\nSaved for: ${dest.absolutePath}")
                        Toast.makeText(this@MainActivity,
                            "Received ${dest.name}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        override fun onPayloadTransferUpdate(
            endpointId: String, update: PayloadTransferUpdate
        ) {
            if (update.totalBytes > 0) {
                val pct = (update.bytesTransferred * 100 / update.totalBytes).toInt()
                when (update.status) {
                    PayloadTransferUpdate.Status.IN_PROGRESS ->
                        setStatus("Transferring... $pct%")
                    PayloadTransferUpdate.Status.SUCCESS ->
                        setStatus("✅ Transfer complete 100%")
                    PayloadTransferUpdate.Status.FAILURE ->
                        setStatus("Transfer fail.")
                    PayloadTransferUpdate.Status.CANCELED ->
                        setStatus("Transfer cancelled.")
                }
            }
        }
    }

    private fun startAdvertising() {
        requestNeededPermissions()
        isCreator = true
        myCode = generateCode()
        bigCode.text = myCode
        val endpointName = myName() + " • " + myCode
        val options = AdvertisingOptions.Builder().setStrategy(strategy).build()
        client.startAdvertising(endpointName, serviceId, connectionCallback, options)
            .addOnSuccessListener {
                setStatus("📣 You dey shout: $endpointName\nOther phone press Join Offline, tap your name.")
            }
            .addOnFailureListener { e ->
                setStatus("Advertising fail: ${e.message}\nON Bluetooth + Location, try again.")
            }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            foundEndpoints[endpointId] = info.endpointName
            refreshNearbyList()
        }

        override fun onEndpointLost(endpointId: String) {
            foundEndpoints.remove(endpointId)
            refreshNearbyList()
        }
    }

    private fun refreshNearbyList() {
        runOnUiThread {
            nearbyList.removeAllViews()
            val typed = codeInput.text.toString().trim().uppercase()
            val entries = foundEndpoints.entries.filter {
                typed.isEmpty() || it.value.uppercase().contains(typed)
            }
            if (entries.isEmpty()) {
                val tv = TextView(this)
                tv.text = if (foundEndpoints.isEmpty())
                    "Searching nearby... make sure other phone don Create."
                else "No person with code $typed nearby."
                nearbyList.addView(tv)
            }
            for ((endpointId, name) in entries) {
                val btn = makeButton("📱 $name", 0xFF334155.toInt())
                btn.setOnClickListener {
                    setStatus("Requesting connection to $name...")
                    client.requestConnection(myName(), endpointId, connectionCallback)
                        .addOnFailureListener { e ->
                            setStatus("Request fail: ${e.message}")
                        }
                }
                nearbyList.addView(btn)
            }
        }
    }

    private fun startDiscovery() {
        requestNeededPermissions()
        isCreator = false
        foundEndpoints.clear()
        refreshNearbyList()
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()
        client.startDiscovery(serviceId, discoveryCallback, options)
            .addOnSuccessListener {
                setStatus("🔍 Searching nearby people...")
            }
            .addOnFailureListener { e ->
                setStatus("Discovery fail: ${e.message}\nON Bluetooth + Location, try again.")
            }
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "*/*"
        startActivityForResult(intent, 200)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            sendFile(uri)
        }
    }

    private fun fileNameOf(uri: Uri): String {
        var name = "onetap-file"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(index) ?: name
            }
        }
        return name
    }

    private fun sendFile(uri: Uri) {
        val endpoint = connectedEndpoint
        if (endpoint == null) {
            setStatus("Connect first before sending.")
            return
        }
        Thread {
            try {
                val name = fileNameOf(uri)
                val temp = File(cacheDir, name)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output -> input.copyTo(output) }
                }
                client.sendPayload(endpoint,
                    Payload.fromBytes(("NAME:$name").toByteArray()))
                client.sendPayload(endpoint, Payload.fromFile(temp))
                setStatus("Sending $name...")
            } catch (e: Exception) {
                setStatus("Send fail: ${e.message}")
            }
        }.start()
    }

    private fun disconnectAll() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        connectedEndpoint = null
        foundEndpoints.clear()
        bigCode.text = ""
        sendBtn.isEnabled = false
        refreshNearbyList()
        setStatus("Disconnected. Create or join to start again.")
    }

    override fun onDestroy() {
        super.onDestroy()
        client.stopAllEndpoints()
    }
}
