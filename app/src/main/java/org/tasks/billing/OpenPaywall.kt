package org.tasks.billing

import android.content.Intent
import androidx.fragment.app.Fragment
import com.todoroo.astrid.activity.MainActivity
import org.koin.android.ext.android.get
import org.tasks.PaywallRequests

fun Fragment.openPaywall(source: String, nameYourPrice: Boolean = true) {
    if (activity is MainActivity) {
        get<PaywallRequests>().open(source = source, cloudOnly = !nameYourPrice)
    } else {
        startActivity(
            Intent(requireContext(), PurchaseActivity::class.java)
                .putExtra(PurchaseActivity.EXTRA_NAME_YOUR_PRICE, nameYourPrice)
                .putExtra(PurchaseActivity.EXTRA_SOURCE, source)
        )
    }
}
