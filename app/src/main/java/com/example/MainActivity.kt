package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ShoppingAppScreen
import com.example.ui.ShoppingViewModel
import com.example.ui.theme.SmartShoppingTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            SmartShoppingTheme {
                val shoppingViewModel: ShoppingViewModel = viewModel(
                    factory = ShoppingViewModel.Factory(application)
                )
                ShoppingAppScreen(viewModel = shoppingViewModel)
            }
        }
    }
}
