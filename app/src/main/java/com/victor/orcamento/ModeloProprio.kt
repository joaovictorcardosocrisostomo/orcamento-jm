package com.victor.orcamento

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Campos que podem ser posicionados no modelo do usuário. Todos são opcionais. */
enum class Campo(val rotulo: String, val exemplo: String, val variasLinhas: Boolean = false) {
    CLIENTE("Cliente", "Maria da Silva"),
    DOCUMENTO("CNPJ / CPF", "12.345.678/0001-90"),
    ENDERECO("Endereço", "Rua das Flores, 100"),
    CONTATO("Contato", "(85) 99999-9999"),
    DESCRICAO("Descrição", "Impermeabilização de laje com manta asfáltica 4mm", true),
    ITENS("Itens", "Manta asfáltica 4mm\nPrimer asfáltico\nMão de obra", true),
    VALOR("Valor", "R$ 1.500,00"),
    OBSERVACOES("Observações", "Pagamento 50% no início e 50% na entrega", true),
    DATA("Data", "30/11/2026"),
}

/**
 * Posição de um campo, relativa à página (0 a 1), para funcionar em qualquer tamanho de tela.
 * x,y = canto de cima à esquerda do texto. largura = fração da largura da página.
 * tamanho = tamanho da letra em pontos, numa página de 595 pt de largura (A4).
 */
data class Posicao(val x: Float, val y: Float, val largura: Float, val tamanho: Float)

object ModeloProprio {
    const val LARGURA_PAGINA = 595f
    private const val PREFS = "modelo_proprio"

    fun arquivo(ctx: Context) = File(ctx.filesDir, "modelo_proprio.png")
    /** Modelo recém-enviado, ainda não confirmado no editor. */
    fun arquivoNovo(ctx: Context) = File(ctx.filesDir, "modelo_novo.png")

    fun existe(ctx: Context) = arquivo(ctx).exists() && carregarPosicoes(ctx).isNotEmpty()

    fun emUso(ctx: Context) = existe(ctx) &&
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("usar", false)

    fun definirUso(ctx: Context, usar: Boolean) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("usar", usar).apply()

    fun carregarPosicoes(ctx: Context): Map<Campo, Posicao> {
        val txt = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("posicoes", null) ?: return emptyMap()
        return try {
            val j = JSONObject(txt)
            Campo.entries.mapNotNull { c ->
                j.optJSONObject(c.name)?.let {
                    c to Posicao(
                        it.getDouble("x").toFloat(), it.getDouble("y").toFloat(),
                        it.getDouble("l").toFloat(), it.getDouble("t").toFloat(),
                    )
                }
            }.toMap()
        } catch (e: Exception) { emptyMap() }
    }

    /** Salva o modelo: precisa de pelo menos um campo. Se havia um modelo novo, ele passa a valer. */
    fun salvar(ctx: Context, posicoes: Map<Campo, Posicao>) {
        require(posicoes.isNotEmpty()) { "Coloque pelo menos um campo no modelo" }
        val novo = arquivoNovo(ctx)
        if (novo.exists()) {
            arquivo(ctx).delete()
            if (!novo.renameTo(arquivo(ctx))) error("Não consegui salvar o modelo")
        }
        val j = JSONObject()
        posicoes.forEach { (c, p) ->
            j.put(c.name, JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble())
                .put("l", p.largura.toDouble()).put("t", p.tamanho.toDouble()))
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("posicoes", j.toString()).putBoolean("usar", true).apply()
    }

    fun descartarNovo(ctx: Context) { arquivoNovo(ctx).delete() }

    /** Converte a imagem ou a 1ª página do PDF escolhido numa imagem PNG guardada no app. */
    fun importar(ctx: Context, uri: Uri) {
        val tipo = ctx.contentResolver.getType(uri).orEmpty()
        val bmp = if (tipo == "application/pdf" || uri.toString().lowercase().endsWith(".pdf")) {
            renderizarPdf(ctx, uri)
        } else {
            decodificarImagem(ctx, uri)
        }
        arquivoNovo(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun renderizarPdf(ctx: Context, uri: Uri): Bitmap {
        val fd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: error("Não consegui abrir o PDF")
        fd.use {
            PdfRenderer(it).use { pdf ->
                if (pdf.pageCount == 0) error("O PDF está vazio")
                pdf.openPage(0).use { pag ->
                    val largura = 1654 // ~200 dpi numa folha A4
                    val altura = (largura.toLong() * pag.height / pag.width).toInt()
                    val bmp = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    pag.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bmp
                }
            }
        }
    }

    private fun decodificarImagem(ctx: Context, uri: Uri): Bitmap {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
        if (limites.outWidth <= 0) error("Esse arquivo não é uma imagem nem um PDF")
        var amostra = 1
        while (maxOf(limites.outWidth, limites.outHeight) / amostra > 2400) amostra *= 2
        val lida = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = amostra })
        } ?: error("Não consegui abrir a imagem")
        // fundo branco (imagens PNG com transparência)
        val bmp = Bitmap.createBitmap(lida.width, lida.height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply { drawColor(Color.WHITE); drawBitmap(lida, 0f, 0f, null) }
        lida.recycle()
        return bmp
    }

    fun texto(o: Orcamento, c: Campo): String = when (c) {
        Campo.CLIENTE -> o.cliente
        Campo.DOCUMENTO -> o.documento
        Campo.ENDERECO -> o.endereco
        Campo.CONTATO -> o.contato
        Campo.DESCRICAO -> o.descricao
        Campo.ITENS -> o.listaItens().joinToString("\n")
        Campo.VALOR -> o.valor
        Campo.OBSERVACOES -> o.observacoes
        Campo.DATA -> SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("pt-BR")).format(Date())
    }.trim()

    /** Altura da página em pontos, mantendo a proporção do modelo. */
    fun alturaPagina(bmp: Bitmap) = (LARGURA_PAGINA * bmp.height / bmp.width).toInt()

    /** Desenha o modelo do usuário e escreve cada campo na posição escolhida. */
    fun desenhar(c: Canvas, modelo: Bitmap, o: Orcamento, posicoes: Map<Campo, Posicao>) {
        val w = LARGURA_PAGINA
        val h = alturaPagina(modelo).toFloat()
        c.drawBitmap(modelo, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        posicoes.forEach { (campo, p) ->
            val s = texto(o, campo)
            if (s.isBlank()) return@forEach
            val tinta = TextPaint().apply { isAntiAlias = true; color = Color.BLACK; textSize = p.tamanho }
            val larguraPx = (p.largura * w).toInt().coerceAtLeast(20)
            val layout = StaticLayout.Builder.obtain(s, 0, s.length, tinta, larguraPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1f, 1f)
                .build()
            c.save()
            c.translate(p.x * w, p.y * h)
            layout.draw(c)
            c.restore()
        }
    }
}
