@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.apexenem.android.ui.screens

import androidx.compose.ui.composed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import com.apexenem.android.data.Account
import com.apexenem.android.data.ApexApi
import com.apexenem.android.data.Backend
import com.apexenem.android.data.ageFromIso
import com.apexenem.android.data.birthError
import com.apexenem.android.data.birthToIso
import com.apexenem.android.data.str
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.Place
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.apexenem.android.data.HCaptchaHelper
import com.apexenem.android.data.SessionStore
import com.apexenem.android.ui.components.Logo
import com.apexenem.android.ui.components.LogoVariant
import com.apexenem.android.ui.theme.ApexColors
import androidx.lifecycle.lifecycleScope
import com.apexenem.android.data.SavedPasswords
import kotlinx.coroutines.launch

// Cores exatas do AuthView web: bg-gradient-to-br from-[#1b1574] via-[#3525cd] to-[#712ae2]
private val HeroStart = Color(0xFF1B1574)
private val HeroMid   = Color(0xFF3525CD)
private val HeroEnd   = Color(0xFF712AE2)
private val HeroAccent = Color(0xFFDAD7FF)

/** Estado e região, iguais a src/data/brazil-locations.ts. */
private val ESTADOS = listOf(
    "Acre" to "Norte", "Alagoas" to "Nordeste", "Amapá" to "Norte", "Amazonas" to "Norte",
    "Bahia" to "Nordeste", "Ceará" to "Nordeste", "Distrito Federal" to "Centro-Oeste", "Espírito Santo" to "Sudeste",
    "Goiás" to "Centro-Oeste", "Maranhão" to "Nordeste", "Mato Grosso" to "Centro-Oeste", "Mato Grosso do Sul" to "Centro-Oeste",
    "Minas Gerais" to "Sudeste", "Pará" to "Norte", "Paraíba" to "Nordeste", "Paraná" to "Sul",
    "Pernambuco" to "Nordeste", "Piauí" to "Nordeste", "Rio de Janeiro" to "Sudeste", "Rio Grande do Norte" to "Nordeste",
    "Rio Grande do Sul" to "Sul", "Rondônia" to "Norte", "Roraima" to "Norte", "Santa Catarina" to "Sul",
    "São Paulo" to "Sudeste", "Sergipe" to "Nordeste", "Tocantins" to "Norte",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(onEnter: () -> Unit) {
    var isLogin by rememberSaveable { mutableStateOf(true) }
    var email by rememberSaveable { mutableStateOf("") }
    var senha by rememberSaveable { mutableStateOf("") }
    var nome by rememberSaveable { mutableStateOf("") }
    var birth by rememberSaveable { mutableStateOf("") }
    var parentEmail by rememberSaveable { mutableStateOf("") }
    var parentConsent by rememberSaveable { mutableStateOf(false) }
    var estado by rememberSaveable { mutableStateOf("") }
    var cidade by rememberSaveable { mutableStateOf("") }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var acceptedTerms by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SessionStore(ctx) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current

    var pickedPassword by remember { mutableStateOf<String?>(null) }

    fun forgotPassword() {
        errorMsg = null; infoMsg = null
        if (!email.contains("@")) { errorMsg = "Digite seu e-mail acima e toque de novo em Esqueci minha senha."; return }
        loading = true
        scope.launch {
            try {
                Backend.apiPost("/api/password-reset-request", buildJsonObject { put("email", email.trim().lowercase()) }, authed = false)
                infoMsg = "Se este e-mail tiver uma conta, o link para criar uma nova senha chega em alguns minutos. Confira também o spam."
            } catch (e: Exception) { errorMsg = e.message ?: "Não foi possível enviar o link agora." }
            loading = false
        }
    }

    fun submit() {
        errorMsg = null; infoMsg = null
        if (email.isBlank() || senha.isBlank()) {
            errorMsg = "Preencha e-mail e senha."
            return
        }
        if (!isLogin && !acceptedTerms) {
            errorMsg = "Aceite os Termos e a Política de Privacidade."
            return
        }
        if (!isLogin && senha.length < 8) {
            errorMsg = "A senha precisa de pelo menos 8 caracteres."
            return
        }
        if (!isLogin) {
            errorMsg = birthError(birth, email, parentEmail, parentConsent)
                ?: if (nome.isBlank()) "Informe seu nome." else if (estado.isBlank()) "Selecione um estado." else if (cidade.isBlank()) "Informe sua cidade." else null
            if (errorMsg != null) return
        }
        loading = true
        scope.launch {
            if (!isLogin) {
                val access = runCatching { Backend.apiPost("/api/auth-access", buildJsonObject { put("email", email.trim().lowercase()) }, authed = false) }.getOrNull()
                if (access.str("restricted") == "true" && access.str("allowed") != "true") {
                    loading = false; errorMsg = "Este e-mail não está na lista de acesso autorizado. Peça acesso ao Beta pelo site."
                    return@launch
                }
            }
            // Se hCaptcha estiver configurado, pede o token primeiro.
            var captcha: String? = null
            if (HCaptchaHelper.isEnabled) {
                val activity = ctx.findFragmentActivity()
                if (activity == null) {
                    loading = false
                    errorMsg = "Não foi possível abrir a verificação hCaptcha."
                    return@launch
                } else {
                    captcha = HCaptchaHelper.verify(activity)
                    if (captcha == null) {
                        loading = false
                        errorMsg = "Verificação hCaptcha falhou: ${HCaptchaHelper.lastError ?: "cancelada"}"
                        return@launch
                    }
                }
            }
            val result = if (isLogin) ApexApi.signIn(email, senha, captcha)
            else {
                val iso = birthToIso(birth)!!
                val minor = ageFromIso(iso)!! < 18
                // Os mesmos campos do cadastro do site; o banco recusa conta sem data de nascimento.
                ApexApi.signUp(email, senha, buildJsonObject {
                    put("name", nome.trim()); put("region", ESTADOS.first { it.first == estado }.second); put("state", estado); put("city", cidade.trim())
                    put("birthdate", iso); put("is_minor", minor); put("consent_version", Account.CONSENT_VERSION)
                    if (minor) { put("parent_email", parentEmail.trim().lowercase()); put("parent_consent_at", Account.nowIso()) }
                }, captcha)
            }
            loading = false
            when (result) {
                is ApexApi.Result.Ok -> {
                    val act = ctx.findFragmentActivity()
                    val (e, s) = email to senha
                    // No escopo da Activity: esta tela sai de cena assim que a sessao e salva
                    if (act != null && s != pickedPassword) act.lifecycleScope.launch { SavedPasswords.offerSave(act, e, s) }
                    store.save(result.value)
                    onEnter()
                }
                is ApexApi.Result.Err -> {
                    errorMsg = result.message
                }
            }
        }
    }

    // Folha do Google com as senhas salvas de apexenem.com.br
    fun useSaved(auto: Boolean) {
        val act = ctx.findFragmentActivity() ?: return
        scope.launch {
            when (val r = SavedPasswords.pick(act)) {
                is SavedPasswords.Result.Found -> { isLogin = true; email = r.email; senha = r.password; pickedPassword = r.password; submit() }
                SavedPasswords.Result.Cancelled -> Unit
                SavedPasswords.Result.None -> if (!auto) errorMsg = "O Google ainda não liberou senhas para o app. Entre digitando a senha e aceite salvar: na próxima vez ela aparece aqui."
                SavedPasswords.Result.Unavailable -> if (!auto) errorMsg = "Não foi possível abrir as senhas salvas."
            }
        }
    }
    LaunchedEffect(Unit) { useSaved(auto = true) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
    ) {

        // Card do formulário (equivalente à coluna 7 do AuthView)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .statusBarsPadding()
                .padding(top = 20.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Logo(variant = LogoVariant.Horizontal, modifier = Modifier.height(40.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                "Bem-vindo à excelência na preparação para o ENEM",
                fontSize = 13.sp,
                color = ApexColors.Slate500,
                modifier = Modifier.padding(horizontal = 24.dp),
            )

            Spacer(Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    // Tab Login / Cadastro (idêntico ao web)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ApexColors.Slate100)
                            .padding(4.dp),
                    ) {
                        TabPill(text = "Login", selected = isLogin, modifier = Modifier.weight(1f)) { isLogin = true }
                        TabPill(text = "Cadastro", selected = !isLogin, modifier = Modifier.weight(1f)) { isLogin = false }
                    }

                    Spacer(Modifier.height(20.dp))

                    if (!isLogin) {
                        FieldLabel("Nome Completo")
                        OutlinedField(
                            value = nome, onValueChange = { nome = it },
                            placeholder = "Seu nome completo",
                            leading = Icons.Outlined.Person,
                        )
                        Spacer(Modifier.height(14.dp))
                    }

                    FieldLabel("E-mail")
                    OutlinedField(
                        value = email, onValueChange = { email = it },
                        placeholder = "nome@exemplo.com",
                        leading = Icons.Outlined.Email,
                        keyboardType = KeyboardType.Email,
                        autofill = listOf(androidx.compose.ui.autofill.AutofillType.EmailAddress, androidx.compose.ui.autofill.AutofillType.Username),
                    )
                    Spacer(Modifier.height(14.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        FieldLabel("Senha")
                        if (isLogin) {
                            Text(
                                "Esqueci minha senha",
                                fontSize = 11.sp,
                                color = ApexColors.Blue600,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(enabled = !loading) { forgotPassword() }.padding(vertical = 6.dp),
                            )
                        }
                    }
                    OutlinedField(
                        value = senha, onValueChange = { senha = it },
                        placeholder = "••••••••",
                        leading = Icons.Outlined.Lock,
                        trailing = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        onTrailingClick = { showPassword = !showPassword },
                        keyboardType = KeyboardType.Password,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        autofill = listOf(if (isLogin) androidx.compose.ui.autofill.AutofillType.Password else androidx.compose.ui.autofill.AutofillType.NewPassword),
                    )

                    if (!isLogin) {
                        Spacer(Modifier.height(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            BirthFields(birth, { birth = it }, parentEmail, { parentEmail = it }, parentConsent) { parentConsent = it }
                            Column {
                                FieldLabel("Estado")
                                var openUf by remember { mutableStateOf(false) }
                                Box {
                                    Text(estado.ifBlank { "Selecione" }, fontSize = 14.sp, color = if (estado.isBlank()) ApexColors.Slate400 else ApexColors.Slate800,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ApexColors.Slate50)
                                            .border(1.dp, ApexColors.Slate200, RoundedCornerShape(12.dp)).clickable { openUf = true }.padding(14.dp))
                                    DropdownMenu(openUf, { openUf = false }) {
                                        ESTADOS.forEach { (uf, _) -> DropdownMenuItem({ Text(uf) }, { estado = uf; openUf = false }) }
                                    }
                                }
                            }
                            Column {
                                FieldLabel("Cidade")
                                OutlinedField(value = cidade, onValueChange = { cidade = it }, placeholder = "Sua cidade", leading = Icons.Outlined.Place)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ApexColors.Slate100)
                                .padding(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Checkbox(
                                checked = acceptedTerms,
                                onCheckedChange = { acceptedTerms = it },
                                colors = CheckboxDefaults.colors(checkedColor = ApexColors.Blue600),
                            )
                            Text(
                                "Li e aceito os Termos de Uso e a Política de Privacidade do ApexEnem.",
                                fontSize = 11.sp,
                                color = ApexColors.Slate600,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            listOf("Ler os Termos" to "termos", "Ler a Privacidade" to "privacidade").forEach { (label, page) ->
                                Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ApexColors.Blue600,
                                    modifier = Modifier.clickable { runCatching { uri.openUri("https://www.apexenem.com.br/$page") } }.padding(vertical = 8.dp))
                            }
                        }
                    }

                    infoMsg?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = ApexColors.Slate600, modifier = Modifier.padding(top = 10.dp)) }
                    errorMsg?.let { msg ->
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFFEE2E2))
                                .padding(10.dp),
                        ) {
                            Text("Aviso: $msg", fontSize = 11.sp, color = Color(0xFF991B1B), lineHeight = 15.sp)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { submit() },
                        enabled = !loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ApexColors.Blue600,
                            contentColor = Color.White,
                        ),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Aguarde…", fontWeight = FontWeight.Bold)
                        } else {
                            Text(if (isLogin) "Entrar" else "Criar Conta", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Outlined.ArrowForward, null)
                        }
                    }

                    if (isLogin) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { useSaved(auto = false) }, enabled = !loading, shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Outlined.Key, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Usar senha salva", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Text(
                            if (isLogin) "Não tem uma conta? " else "Já possui conta? ",
                            fontSize = 12.sp, color = ApexColors.Slate400,
                        )
                        Text(
                            if (isLogin) "Cadastrar-se" else "Entrar na conta",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = ApexColors.Blue600,
                            modifier = Modifier.clickable { isLogin = !isLogin },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "Estude com IAs de ponta para a Apex Enem.",
                fontSize = 10.sp,
                fontFamily = com.apexenem.android.ui.theme.ApexMono,
                color = ApexColors.Slate400,
            )
        }
        // Hero roxo agora fica abaixo do formulario (pedido do Fernando)
        HeroSection()
    }
}

@Composable
private fun HeroSection() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(380.dp)
            .background(Brush.linearGradient(listOf(HeroStart, HeroMid, HeroEnd))),
    ) {
        // Grid pattern + círculos tracejados (equivalente ao SVG grid do web)
        Canvas(Modifier.fillMaxSize()) {
            val stepPx = 40.dp.toPx()
            val gridColor = Color.White.copy(alpha = 0.10f)
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
                x += stepPx
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                y += stepPx
            }
            // Dois círculos tracejados grandes (iguais ao SVG do web)
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = size.minDimension * 0.4f,
                center = Offset(size.width * 0.2f, size.height * 0.3f),
                style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 15f))),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = size.minDimension * 0.5f,
                center = Offset(size.width * 0.8f, size.height * 0.75f),
                style = Stroke(width = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 10f))),
            )
        }

        // Blob accent (equivalente ao bg-[#712ae2] rounded-full blur-[120px] opacity-40)
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset(x = (-80).dp, y = 60.dp)
                .size(220.dp)
                .background(HeroEnd.copy(alpha = 0.35f), shape = androidx.compose.foundation.shape.CircleShape),
        )

        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        ) {
            // Logo invertida (brightness-0 invert do web)
            Logo(
                variant = LogoVariant.FaviconA,
                modifier = Modifier.height(32.dp),
                colorFilter = ColorFilter.tint(Color.White),
            )

            Spacer(Modifier.weight(1f))

            Text(
                "Alcance seu ápice no ENEM",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 34.sp,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    "com ApexEnem",
                    color = HeroAccent,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Plataforma inteligente com correção de redações por IA e simulados personalizados.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroFeatureCard("✨", "Correção Instantânea", "Análise por IA seguindo a Cartilha 2025.", Modifier.weight(1f))
                HeroFeatureCard("📈", "Evolução Monitorada", "Sua pontuação crescendo a cada simulado.", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "PLATAFORMA EDUCACIONAL ADAPTATIVA © 2026",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 9.sp,
                fontFamily = com.apexenem.android.ui.theme.ApexMono,
            )
        }
    }
}

@Composable
private fun HeroFeatureCard(emoji: String, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(12.dp),
    ) {
        Text(emoji, fontSize = 20.sp)
        Spacer(Modifier.height(4.dp))
        Text(title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp, lineHeight = 13.sp)
    }
}

@Composable
private fun TabPill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            fontSize = 13.sp,
            color = if (selected) ApexColors.Blue600 else ApexColors.Slate500,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ApexColors.Slate600)
    Spacer(Modifier.height(4.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leading: androidx.compose.ui.graphics.vector.ImageVector,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onTrailingClick: (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    autofill: List<androidx.compose.ui.autofill.AutofillType> = emptyList(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, fontSize = 13.sp, color = ApexColors.Slate400) },
        leadingIcon = { Icon(leading, null, tint = ApexColors.Slate400, modifier = Modifier.size(18.dp)) },
        trailingIcon = if (trailing != null) {
            {
                Icon(
                    trailing, null,
                    tint = ApexColors.Slate400,
                    modifier = Modifier.size(18.dp).clickable { onTrailingClick?.invoke() },
                )
            }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ApexColors.Blue600,
            unfocusedBorderColor = ApexColors.Slate200,
            focusedContainerColor = ApexColors.Slate50,
            unfocusedContainerColor = ApexColors.Slate50,
        ),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = ApexColors.Slate800),
        modifier = Modifier.fillMaxWidth().then(if (autofill.isEmpty()) Modifier else Modifier.autofill(autofill, onValueChange)),
    )
}

/** Liga o campo ao preenchimento automático do Android (Google Senhas). Com o assetlinks.json do site,
 *  o sistema oferece as senhas salvas de apexenem.com.br. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.autofill(types: List<androidx.compose.ui.autofill.AutofillType>, onFill: (String) -> Unit): Modifier = composed {
    val node = remember { androidx.compose.ui.autofill.AutofillNode(autofillTypes = types, onFill = onFill) }
    val tree = androidx.compose.ui.platform.LocalAutofillTree.current
    val af = androidx.compose.ui.platform.LocalAutofill.current
    DisposableEffect(node) { tree += node; onDispose { } }
    this.onGloballyPositioned { node.boundingBox = it.boundsInWindow() }
        .onFocusChanged { if (it.isFocused) af?.requestAutofillForNode(node) else af?.cancelAutofillForNode(node) }
}


private tailrec fun android.content.Context.findFragmentActivity(): androidx.fragment.app.FragmentActivity? = when (this) {
    is androidx.fragment.app.FragmentActivity -> this
    is android.content.ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
