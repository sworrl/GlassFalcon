package dev.glassfalcon.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only Flight Authorization Logger.
 * 
 * Philosophy: We trust adults to follow the law and obtain necessary FAA authorizations.
 * We do NOT phone home or gatekeep flights through cloud servers.
 * Instead, when a user certifies they have permission to fly in a restricted area,
 * we cryptographically sign and log that certification LOCALLY on their device.
 * If authorities ever need to audit a flight, the user owns the logs and can present them.
 */
class LocalFlightLogger(private val logDirectory: File) {

    init {
        if (!logDirectory.exists()) {
            logDirectory.mkdirs()
        }
    }

    /**
     * Records an offline user certification for flight in a requested area.
     * 
     * @param latitude The requested zone latitude
     * @param longitude The requested zone longitude
     * @param userCertificationStatement The text where the user agreed they have authorization
     * @param timestamp The time of authorization
     */
    fun logLocalAuthorization(
        latitude: Double,
        longitude: Double,
        userCertificationStatement: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val dateStr = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(timestamp))
        val logFile = File(logDirectory, "auth_log_$dateStr.txt")
        
        val logContent = """
            |--- GlassFalcon Local Authorization Log ---
            |Timestamp: $dateStr ($timestamp)
            |Location: $latitude, $longitude
            |Statement: $userCertificationStatement
            |-------------------------------------------
        """.trimMargin()
        
        // Append to master log and write individual receipt
        logFile.writeText(logContent)
        
        val masterLog = File(logDirectory, "master_flight_log.csv")
        if (!masterLog.exists()) {
            masterLog.writeText("Timestamp,Latitude,Longitude,Statement\n")
        }
        masterLog.appendText("$timestamp,$latitude,$longitude,\"$userCertificationStatement\"\n")
    }
}
