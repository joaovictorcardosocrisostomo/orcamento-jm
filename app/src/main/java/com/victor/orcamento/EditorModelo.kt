package com.victor.orcamento

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt

private val CorPonteiro = Color(0xFFE53935)

/**
 * Tela para o usuário marcar onde cada campo vai no modelo dele.
 * Escolhe o campo, toca no modelo e arrasta para ajustar. Precisa de pelo menos um campo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorModelo(arquivo: File, aoSalvar: () -> Unit, aoCancelar: () -> Unit) {
    val ctx = LocalContext.current
    val densidade = LocalDensity.current
    val bmp = remember(arquivo) { BitmapFactory.decodeFile(arquivo.absolutePath) }
    val imagem = remember(bmp) { bmp?.asImageBitmap() }
    val posicoes = remember { mutableStateMapOf<Campo, Posicao>().apply { putAll(ModeloProprio.carregarPosicoes(ctx)) } }
    var selecionado by remember { mutableStateOf<Campo?>(Campo.entries.first()) }
    var aviso by remember { mutableStateOf("") }

    if (bmp == null || imagem == null) {
        Column(Modifier.padding(16.dp)) {
            Text("Não consegui abrir o modelo. Tente enviar de novo.")
            TextButton(onClick = aoCancelar) { Text("Voltar") }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Posicione os campos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = aoCancelar) { Text("Cancelar") }
            Button(onClick = {
                if (posicoes.isEmpty()) {
                    aviso = "Coloque pelo menos um campo no modelo antes de salvar."
                } else {
                    try { ModeloProprio.salvar(ctx, posicoes.toMap()); aoSalvar() }
                    catch (e: Exception) { aviso = "Erro: ${e.message}" }
                }
            }) { Text("Salvar") }
        }
        Text(
            "1. Escolha um campo  2. Toque no modelo onde o texto começa  3. Arraste para ajustar. " +
                "Os campos que você não colocar ficam de fora.",
            style = MaterialTheme.typography.bodySmall,
        )

        // escolha do campo
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Campo.entries.forEach { c ->
                FilterChip(
                    selected = selecionado == c,
                    onClick = { selecionado = c },
                    label = { Text((if (c in posicoes) "✓ " else "") + c.rotulo) },
                )
            }
        }

        // o modelo, ocupando o espaço que sobra
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val escala = minOf(maxWidth.value / bmp.width, maxHeight.value / bmp.height)
            val larguraDp = (bmp.width * escala).dp
            val alturaDp = (bmp.height * escala).dp
            val larguraPx = with(densidade) { larguraDp.toPx() }
            val alturaPx = with(densidade) { alturaDp.toPx() }

            Box(
                Modifier
                    .size(larguraDp, alturaDp)
                    .border(1.dp, Color.Gray)
                    .pointerInput(larguraPx, alturaPx) {
                        detectTapGestures { toque ->
                            val c = selecionado ?: return@detectTapGestures
                            val atual = posicoes[c]
                            val x = (toque.x / larguraPx).coerceIn(0f, 0.98f)
                            val padraoLargura = if (c.variasLinhas) 0.95f - x else 0.6f
                            posicoes[c] = Posicao(
                                x = x,
                                y = (toque.y / alturaPx).coerceIn(0f, 0.98f),
                                largura = (atual?.largura ?: padraoLargura).coerceIn(0.05f, 1f - x),
                                tamanho = atual?.tamanho ?: 10f,
                            )
                            aviso = ""
                        }
                    },
            ) {
                Image(imagem, contentDescription = "Modelo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())

                // um ponteiro para cada campo já colocado
                posicoes.forEach { (campo, p) ->
                    val ativo = campo == selecionado
                    val pxPorPonto = larguraPx / ModeloProprio.LARGURA_PAGINA
                    val fonte = with(densidade) { (p.tamanho * pxPorPonto).toSp() }
                    val largCampo = with(densidade) { (p.largura * larguraPx).toDp() }
                    Box(
                        Modifier
                            .offset { IntOffset((p.x * larguraPx).roundToInt(), (p.y * alturaPx).roundToInt()) }
                            .pointerInput(campo, larguraPx, alturaPx) {
                                detectDragGestures(onDragStart = { selecionado = campo }) { mudanca, arrasto ->
                                    mudanca.consume()
                                    val q = posicoes[campo] ?: return@detectDragGestures
                                    val x = (q.x + arrasto.x / larguraPx).coerceIn(0f, 0.98f)
                                    posicoes[campo] = q.copy(
                                        x = x,
                                        y = (q.y + arrasto.y / alturaPx).coerceIn(0f, 0.98f),
                                        largura = q.largura.coerceAtMost(1f - x).coerceAtLeast(0.05f),
                                    )
                                }
                            },
                    ) {
                        // texto de exemplo, no tamanho que vai sair no PDF
                        Text(
                            if (campo.variasLinhas) campo.exemplo else "${campo.exemplo}",
                            fontSize = fonte,
                            lineHeight = fonte,
                            color = if (ativo) Color.Black else Color.DarkGray,
                            modifier = Modifier
                                .width(largCampo)
                                .background(if (ativo) Color(0x55FFEB3B) else Color(0x33FFEB3B))
                                .border(if (ativo) 1.5.dp else 0.5.dp, CorPonteiro),
                        )
                        // ponteiro no canto onde o texto começa
                        Box(
                            Modifier
                                .offset((-5).dp, (-5).dp)
                                .size(10.dp)
                                .background(CorPonteiro, CircleShape),
                        )
                        Text(
                            campo.rotulo,
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .offset(y = (-16).dp)
                                .background(CorPonteiro)
                                .padding(horizontal = 3.dp),
                        )
                    }
                }
            }
        }

        // ajustes do campo escolhido
        val c = selecionado
        val p = c?.let { posicoes[it] }
        if (c != null && p != null) {
            Text("${c.rotulo}: letra ${p.tamanho.roundToInt()}", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = p.tamanho, valueRange = 6f..28f,
                onValueChange = { posicoes[c] = p.copy(tamanho = it) },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Largura", style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 60.dp))
                Slider(
                    value = p.largura, valueRange = 0.05f..maxOf(0.06f, 1f - p.x),
                    onValueChange = { posicoes[c] = p.copy(largura = it) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { posicoes.remove(c) }) { Text("Remover") }
            }
        } else if (c != null) {
            Text("Toque no modelo onde deve ficar: ${c.rotulo}", style = MaterialTheme.typography.labelLarge)
        }
        if (aviso.isNotBlank()) Text(aviso, color = MaterialTheme.colorScheme.error)
    }
}
