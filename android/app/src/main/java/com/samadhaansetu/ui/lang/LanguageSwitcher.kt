package com.samadhaansetu.ui.lang

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.samadhaansetu.R
import com.samadhaansetu.data.db.DataStoreManager
import kotlinx.coroutines.launch

private val LANGS = listOf("en", "hi", "bn")
private val LABELS = listOf("English", "हिन्दी", "বাংলা")

/**
 * Web LanguageSwitcher parity: en|hi|bn Spinner, persisted to DataStore
 * (same store the API layer reads for Accept-Language), applied via
 * LocaleHelper + Activity.recreate(). Survives process kill (disk read
 * in attachBaseContext).
 */
@Composable
fun LanguageSwitcher(
    store: DataStoreManager,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    val current by store.lang.collectAsState(initial = LocaleHelper.currentLang(context))

    AndroidView(
        factory = { ctx ->
            Spinner(ctx).apply {
                adapter = ArrayAdapter(
                    ctx,
                    android.R.layout.simple_spinner_item,
                    LABELS,
                ).also {
                    it.setDropDownViewResource(
                        android.R.layout.simple_spinner_dropdown_item,
                    )
                }
                contentDescription = ctx.getString(R.string.language)
            }
        },
        update = { spinner ->
            val want = LANGS.indexOf(current).coerceAtLeast(0)
            if (spinner.selectedItemPosition != want) {
                spinner.setSelection(want, false)
            }
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?, view: View?, position: Int, id: Long,
                ) {
                    val next = LANGS[position]
                    if (next == current) return
                    scope.launch {
                        store.setLang(next)
                        activity?.recreate()
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        },
        modifier = modifier.testTag("langSwitcher"),
    )
}
