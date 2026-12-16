package app.pfcs.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pfcs.core.L
import app.pfcs.resources.Res
import app.pfcs.resources.poppins_semibold
import app.pfcs.resources.sojka_icon
import app.pfcs.resources.sojka_logo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource

/** Brand colours of the Sojka logo. */
val BrandNavy = Color(0xFF1E2A44)
val BrandBlue = Color(0xFF2F6FD6)

/** Poppins SemiBold, the font of the Sojka wordmark. */
@Composable
fun brandFont() = FontFamily(Font(Res.font.poppins_semibold, FontWeight.SemiBold))

/** The blue Sojka icon. */
@Composable
fun BrandIcon(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(Res.drawable.sojka_icon), null, modifier.size(size))
}

/** Icon and name side by side, as in the logo; used in the top bar. */
@Composable
fun BrandTitle(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BrandIcon(30.dp)
        Text(name, fontFamily = brandFont(), fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = color)
    }
}

/** Start screen: the full logo on white, faded in, then [onDone]. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(450))
        delay(900)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        Column(Modifier.alpha(fade.value), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(Res.drawable.sojka_logo), "Sojka",
                Modifier.fillMaxWidth(0.72f).padding(horizontal = 8.dp),
            )
            Text(
                L("Personal finance", "Lične finansije"),
                Modifier.padding(top = 12.dp),
                fontFamily = brandFont(), fontSize = 16.sp, color = BrandNavy.copy(alpha = 0.7f), letterSpacing = 1.sp,
            )
        }
    }
}
