package fi.remonttireitti.r1.legacy

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import java.util.Locale

/**
 * Kylmäpiirin kaavio koko näytöllä.
 *
 * Näkymä näyttää saman kaavion kuin mittausnäkymä, mutta ilman mittauskortin
 * muuta sisältöä. Tiedot tulevat [R1CircuitState]-muuttujasta, jonka
 * mittausnäkymä päivittää kerran sekunnissa.
 */
class R1CircuitActivity : Activity() {

    private lateinit var circuitView: R1CircuitView
    private lateinit var statusText: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val updateTask = object : Runnable {
        override fun run() {
            refreshCircuit()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_circuit)

        circuitView = findViewById(R.id.circuitFullView)
        statusText = findViewById(R.id.circuitStatus)
        findViewById<Button>(R.id.circuitCloseButton).setOnClickListener { finish() }

        refreshCircuit()
    }

    override fun onResume() {
        super.onResume()
        handler.post(updateTask)
    }

    override fun onPause() {
        handler.removeCallbacks(updateTask)
        super.onPause()
    }

    /** Päivittää kaavion ja tilarivin viimeisimmistä arvoista. */
    private fun refreshCircuit() {
        val model = R1CircuitState.model
        circuitView.update(model)
        statusText.text = buildString {
            append(model.fluid)
            model.cop?.let { append(" · COP ${format(it, 2)}") }
            model.electricalPowerKw?.let { append(" · ${format(it, 2)} kW") }
            if (model.cop == null && model.electricalPowerKw == null) {
                append(" · ei mitattuja arvoja")
            }
        }
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla. */
    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)
}
