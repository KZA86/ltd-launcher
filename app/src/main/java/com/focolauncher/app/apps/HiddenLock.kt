package com.focolauncher.app.apps

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.focolauncher.app.R
import com.focolauncher.app.ui.dp
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Senha opcional da lista de apps ocultos, com pergunta de recuperação.
 * Guarda só o resumo SHA-256 com sal (nunca a senha ou a resposta em texto).
 * shortcut: protege contra curiosos, não contra quem tem acesso root ao aparelho.
 */
object HiddenLock {

    private fun prefs(c: Context) = c.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun hasPassword(c: Context) = prefs(c).contains("pw_hash")
    fun hasQuestion(c: Context) = prefs(c).contains("q_text")

    fun hash(salt: String, text: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + text).toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun normalize(answer: String) = answer.trim().lowercase()

    /** Sem senha: libera na hora. Com senha: pede, com opção "esqueci". */
    fun unlock(c: Context, onOk: () -> Unit) {
        if (!hasPassword(c)) { onOk(); return }
        val input = field(c, c.getString(R.string.pw_enter), password = true)
        val dlg = AlertDialog.Builder(c)
            .setTitle(R.string.pw_title)
            .setView(wrap(c, input))
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.pw_forgot) { _, _ -> forgot(c, onOk) }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val p = prefs(c)
            if (hash(p.getString("pw_salt", "")!!, input.text.toString()) == p.getString("pw_hash", null)) {
                dlg.dismiss(); onOk()
            } else input.error = c.getString(R.string.pw_wrong)
        }
    }

    /** Define uma senha nova (pede duas vezes) e, em seguida, a pergunta de recuperação. */
    fun setPassword(c: Context, onDone: () -> Unit = {}) {
        val a = field(c, c.getString(R.string.pw_new), password = true)
        val b = field(c, c.getString(R.string.pw_confirm), password = true)
        val dlg = AlertDialog.Builder(c)
            .setTitle(R.string.pw_set)
            .setView(wrap(c, a, b))
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pw = a.text.toString()
            when {
                pw.length < 4 -> a.error = c.getString(R.string.pw_too_short)
                pw != b.text.toString() -> b.error = c.getString(R.string.pw_mismatch)
                else -> {
                    val salt = newSalt()
                    prefs(c).edit().putString("pw_salt", salt).putString("pw_hash", hash(salt, pw)).apply()
                    dlg.dismiss()
                    toast(c, R.string.pw_saved)
                    setQuestion(c, onDone)
                }
            }
        }
    }

    /** Pergunta e resposta para redefinir a senha caso seja esquecida. */
    fun setQuestion(c: Context, onDone: () -> Unit = {}) {
        val q = field(c, c.getString(R.string.pw_question_hint), password = false).apply {
            setText(prefs(c).getString("q_text", ""))
        }
        val ans = field(c, c.getString(R.string.pw_answer_hint), password = false)
        val dlg = AlertDialog.Builder(c)
            .setTitle(R.string.pw_question)
            .setView(wrap(c, q, ans))
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.pw_skip) { _, _ -> onDone() }
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (q.text.isBlank()) { q.error = c.getString(R.string.dlg_task_required); return@setOnClickListener }
            if (ans.text.isBlank()) { ans.error = c.getString(R.string.dlg_task_required); return@setOnClickListener }
            val salt = newSalt()
            prefs(c).edit().putString("q_text", q.text.toString().trim())
                .putString("a_salt", salt).putString("a_hash", hash(salt, normalize(ans.text.toString()))).apply()
            dlg.dismiss(); onDone()
        }
    }

    fun removePassword(c: Context, onDone: () -> Unit = {}) {
        unlock(c) {
            prefs(c).edit().clear().apply()
            toast(c, R.string.pw_removed)
            onDone()
        }
    }

    /** Esqueci a senha: responde a pergunta e define outra. */
    private fun forgot(c: Context, onOk: () -> Unit) {
        val p = prefs(c)
        val question = p.getString("q_text", null)
        if (question == null) { toast(c, R.string.pw_no_question); return }
        val ans = field(c, c.getString(R.string.pw_answer_hint), password = false)
        val dlg = AlertDialog.Builder(c)
            .setTitle(question)
            .setView(wrap(c, ans))
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (hash(p.getString("a_salt", "")!!, normalize(ans.text.toString())) == p.getString("a_hash", null)) {
                dlg.dismiss()
                setPassword(c, onOk)
            } else ans.error = c.getString(R.string.pw_answer_wrong)
        }
    }

    private fun field(c: Context, hint: String, password: Boolean) = EditText(c).apply {
        this.hint = hint
        isSingleLine = true
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    private fun wrap(c: Context, vararg fields: EditText) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(c.dp(22), c.dp(8), c.dp(22), 0)
        fields.forEach { addView(it) }
    }

    private fun toast(c: Context, res: Int) = Toast.makeText(c, res, Toast.LENGTH_SHORT).show()
}
