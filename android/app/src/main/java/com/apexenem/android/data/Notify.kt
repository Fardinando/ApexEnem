package com.apexenem.android.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.apexenem.android.MainActivity
import com.apexenem.android.R
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Notificações do app, geradas no próprio celular:
 *  - lembrete de ofensiva (fim do dia, se ainda não houve ação de estudo hoje);
 *  - alguém te ultrapassou numa sala (checagem periódica do ranking);
 *  - correção de redação concluída (quando o app está em segundo plano).
 * Push vindo do servidor (Firebase) ainda não existe: as checagens rodam a cada ~1 h pelo WorkManager.
 */
object Notify {
    const val CH_STREAK = "ofensiva"
    const val CH_SALAS = "salas"
    const val CH_ESSAY = "redacao"
    private const val WORK = "apex_checks"

    @Volatile var appVisible = false
    private lateinit var app: Context

    fun prefs(ctx: Context) = ctx.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
    fun enabled(ctx: Context, ch: String) = prefs(ctx).getBoolean("notif_$ch", true)
    fun setEnabled(ctx: Context, ch: String, on: Boolean) = prefs(ctx).edit().putBoolean("notif_$ch", on).apply()

    fun init(ctx: Context) {
        app = ctx.applicationContext
        Backend.init(app)
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannels(listOf(
                NotificationChannel(CH_STREAK, "Ofensiva", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Lembrete para não perder seus dias de ofensiva" },
                NotificationChannel(CH_SALAS, "Salas", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Quando um colega te ultrapassa numa sala" },
                NotificationChannel(CH_ESSAY, "Redação", NotificationManager.IMPORTANCE_HIGH).apply { description = "Quando a correção da sua redação fica pronta" },
            ))
        }
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ChecksWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
    }

    fun post(ctx: Context, ch: String, id: Int, title: String, text: String) {
        if (!enabled(ctx, ch)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, ch).setSmallIcon(R.drawable.ic_notification).setColor(0xFF2563EB.toInt())
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    /** Chamado ao terminar a correção. Com o app aberto o resultado já aparece na tela. */
    fun essayDone(title: String, score: Int) {
        if (appVisible || !::app.isInitialized) return
        post(app, CH_ESSAY, 3001, "Sua redação foi corrigida", "\"$title\" recebeu nota estimada de $score. Toque para ver a correção.")
    }

    /** Fim do dia sem ação de estudo e com ofensiva em andamento: lembra uma vez por dia. */
    suspend fun checkStreak(ctx: Context) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val today = Gamification.today()
        val p = prefs(ctx)
        if (hour !in 18..22 || p.getString("streak_notified", null) == today) return
        val uid = Backend.userId() ?: return
        val prof = Backend.sbSelect("profiles", "id=eq.$uid&select=streak,last_login_date").firstOrNull() ?: return
        if (prof.str("last_login_date")?.take(10) == today) return
        val streak = Gamification.effectiveStreak(prof)
        if (streak <= 0) return
        p.edit().putString("streak_notified", today).apply()
        post(ctx, CH_STREAK, 1001, "🔥 Não perca sua ofensiva de $streak ${if (streak == 1) "dia" else "dias"}",
            "Responda uma questão, corrija uma redação ou assista a uma videoaula hoje para manter a sequência.")
    }

    /** Compara o ranking de cada sala com a última checagem e avisa quem passou na sua frente. */
    suspend fun checkSalas(ctx: Context) {
        val p = prefs(ctx)
        Backend.apiGet("/api/salas").arr("salas").forEach { s ->
            val id = s.str("id") ?: return@forEach
            val ranking = runCatching { Backend.apiGet("/api/salas/$id").arr("ranking") }.getOrNull() ?: return@forEach
            val me = ranking.firstOrNull { isMe(it) }?.int("position") ?: return@forEach
            val now = ranking.mapNotNull { r -> r.str("user_id")?.let { it to (r.int("position") ?: 0) } }.toMap()
            val key = "sala_rank_$id"
            val before = p.getString(key, null)?.split(",")?.mapNotNull { it.split(":").takeIf { x -> x.size == 2 }?.let { x -> x[0] to x[1].toInt() } }?.toMap()
            val meBefore = p.getInt("${key}_me", -1)
            p.edit().putString(key, now.entries.joinToString(",") { "${it.key}:${it.value}" }).putInt("${key}_me", me).apply()
            if (before == null || meBefore < 0) return@forEach // primeira checagem: só guarda
            val passou = ranking.filter { r ->
                !isMe(r) && (r.int("position") ?: 99) < me && (before[r.str("user_id")] ?: 99) > meBefore
            }
            passou.firstOrNull()?.let { r ->
                val quem = r.str("name") ?: "Um colega"
                post(ctx, CH_SALAS, 2000 + (id.hashCode() and 0xFFF), "$quem te ultrapassou 😱",
                    "Na sala ${s.str("name") ?: ""} você caiu para ${me}º lugar. Faça uma atividade para recuperar a posição.")
            }
        }
    }
}

private fun isMe(e: kotlinx.serialization.json.JsonElement?) = (e as? kotlinx.serialization.json.JsonObject)?.get("is_me")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } == true

class ChecksWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Backend.init(applicationContext)
        if (Backend.userId() == null) return Result.success()
        Backend.ensureFresh() // mantém a sessão viva mesmo sem abrir o app
        runCatching { Notify.checkStreak(applicationContext) }
        runCatching { Notify.checkSalas(applicationContext) }
        return Result.success()
    }
}

/** Ícone do app: branco ou preto com a logo. "auto" segue o tema do app. */
object IconSwitcher {
    const val AUTO = "auto"; const val LIGHT = "light"; const val DARK = "dark"

    fun choice(ctx: Context): String = Notify.prefs(ctx).getString("icon", AUTO) ?: AUTO
    fun setChoice(ctx: Context, v: String) = Notify.prefs(ctx).edit().putString("icon", v).apply()

    fun apply(ctx: Context) {
        val dark = when (choice(ctx)) { LIGHT -> false; DARK -> true; else -> com.apexenem.android.ui.theme.ThemePrefs.isDark }
        val pm = ctx.packageManager
        val on = android.content.ComponentName(ctx, "com.apexenem.android." + if (dark) "LauncherDark" else "LauncherLight")
        val off = android.content.ComponentName(ctx, "com.apexenem.android." + if (dark) "LauncherLight" else "LauncherDark")
        if (pm.getComponentEnabledSetting(on) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
            pm.getComponentEnabledSetting(off) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) return
        runCatching {
            pm.setComponentEnabledSetting(on, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(off, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
