package com.congelador

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    data class AppItem(val label: String, val pkg: String, val icon: Drawable, val system: Boolean)

    private var all = listOf<AppItem>()
    private var shown = listOf<AppItem>()
    private lateinit var adapter: BaseAdapter
    private lateinit var toggle: Switch
    private lateinit var status: TextView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((12*dp).toInt(), (12*dp).toInt(), (12*dp).toInt(), 0) }

        toggle = Switch(this).apply { text = "Proteção ligada"; textSize = 18f }
        status = TextView(this).apply { setPadding(0, (4*dp).toInt(), 0, (8*dp).toInt()) }
        val search = EditText(this).apply { hint = "Buscar app..."; setSingleLine() }
        val showSys = CheckBox(this).apply { text = "Mostrar apps do sistema" }
        val list = ListView(this)
        root.addView(toggle); root.addView(status); root.addView(search); root.addView(showSys)
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        all = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .map { AppItem(packageManager.getApplicationLabel(it).toString(), it.packageName,
                packageManager.getApplicationIcon(it), (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0) }
            .sortedBy { it.label.lowercase() }

        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = shown[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup): View {
                val a = shown[p]
                val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, (6*dp).toInt(), 0, (6*dp).toInt()) }
                row.addView(ImageView(this@MainActivity).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams((40*dp).toInt(), (40*dp).toInt()))
                row.addView(TextView(this@MainActivity).apply {
                    text = "${a.label}\n${a.pkg}"; textSize = 14f; setPadding((10*dp).toInt(), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                val blocked = a.pkg in Prefs.blocked(this@MainActivity)
                row.addView(TextView(this@MainActivity).apply {
                    text = if (blocked) "🔒 BLOQUEADO" else "🌐 Livre"
                    setTextColor(if (blocked) 0xFFC62828.toInt() else 0xFF2E7D32.toInt())
                })
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, p, _ ->
            val pkg = shown[p].pkg
            val set = Prefs.blocked(this).toMutableSet()
            if (!set.remove(pkg)) set.add(pkg)
            Prefs.setBlocked(this, set)
            adapter.notifyDataSetChanged(); refreshStatus()
            if (Prefs.enabled(this)) BlockVpnService.start(this)
        }

        fun filter() {
            val q = search.text.toString().lowercase()
            shown = all.filter { (showSys.isChecked || !it.system || it.pkg in Prefs.blocked(this)) &&
                (q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q)) }
            adapter.notifyDataSetChanged()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable?) = filter()
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
        showSys.setOnCheckedChangeListener { _, _ -> filter() }
        filter()

        toggle.isChecked = Prefs.enabled(this)
        toggle.setOnCheckedChangeListener { _, on ->
            if (on) {
                val i = VpnService.prepare(this)
                if (i != null) startActivityForResult(i, 1) else turnOn()
            } else { Prefs.setEnabled(this, false); BlockVpnService.stop(this) }
            refreshStatus()
        }
        refreshStatus()
    }

    private fun turnOn() {
        Prefs.setEnabled(this, true)
        BlockVpnService.start(this)
        refreshStatus()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == 1) { if (res == RESULT_OK) turnOn() else toggle.isChecked = false }
    }

    private fun refreshStatus() {
        val n = Prefs.blocked(this).size
        status.text = when {
            !Prefs.enabled(this) -> "Desligado. Toque nos apps para marcar e ligue a proteção."
            n == 0 -> "Ligado, mas nenhum app marcado. Toque em um app da lista."
            else -> "Ativo: $n app(s) sem internet."
        }
    }
}
