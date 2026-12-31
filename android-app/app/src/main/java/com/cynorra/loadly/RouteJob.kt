package com.cynorra.loadly

import android.app.*
import android.app.job.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.cynorra.loadly.model.Load
import com.cynorra.loadly.network.SupabaseClient
import java.text.SimpleDateFormat
import java.util.Locale

class RouteJob : JobService() {
    companion object {
        private const val ID = 7302
        fun settings(c: Context) = c.getSharedPreferences("route_watch", Context.MODE_PRIVATE)
        fun schedule(c: Context, active: Boolean): Boolean {
            val scheduler = c.getSystemService(JobScheduler::class.java) ?: return false
            if (!active) {
                scheduler.cancel(ID)
                settings(c).edit().clear().apply()
                return true
            }
            val job = JobInfo.Builder(ID, ComponentName(c, RouteJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true).setPeriodic(15 * 60 * 1000L).build()
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
        }
    }
    private var running: JobParameters? = null
    override fun onStopJob(params: JobParameters): Boolean { running = null; return true }
    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = settings(this)
        val since = prefs.getLong("since",0)
        if (since == 0L || !LoadlyApplication.isPushEnabled(this)) return false
        val filter = SupabaseClient.Filter().apply {
            originCity = prefs.getString("origin","")
            destinationCity = prefs.getString("destination","")
            truckType = prefs.getString("truck",null)
            originCountryCode = prefs.getString("country",null)
        }
        val min = prefs.getString("min","")?.toDoubleOrNull() ?: 0.0
        val started = System.currentTimeMillis()
        running = params
        SupabaseClient().fetchActiveLoads(50,filter,object : SupabaseClient.ListCallback {
            override fun onError(message: String?) { if (running === params) jobFinished(params,false) }
            override fun onSuccess(result: MutableList<Load>) {
                if (running !== params) return
                running = null
                try {
                    if (prefs.getLong("since",0) != since || !LoadlyApplication.isPushEnabled(this@RouteJob)) return
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
                    val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",Locale.US)
                    val match = result.firstOrNull { load ->
                        val raw = load.createdAt?.replace(Regex("[.][0-9]+"),"") ?: return@firstOrNull false
                        val timestamp = runCatching { date.parse(raw)?.time }.getOrNull() ?: return@firstOrNull false
                        timestamp > since && load.loadType != "empty_truck" &&
                            (min == 0.0 || (load.price ?: 0.0) >= min) && !LoadPreferences.isTaken(this@RouteJob,load.id)
                    }
                    if (match != null) {
                        val intent = PendingIntent.getActivity(this@RouteJob,ID,Intent(this@RouteJob,MarketplaceActivity::class.java),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        val note = NotificationCompat.Builder(this@RouteJob,LoadlyApplication.NOTIFICATION_CHANNEL_ID)
                            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(getString(R.string.app_name))
                            .setContentText(getString(R.string.pro_lane_alert_match_toast,match.originCity,match.destinationCity))
                            .setContentIntent(intent).setAutoCancel(true).build()
                        getSystemService(NotificationManager::class.java)?.notify(ID,note)
                    }
                    prefs.edit().putLong("since", started).apply()
                } finally { jobFinished(params,false) }
            }
        })
        return true
    }
}
