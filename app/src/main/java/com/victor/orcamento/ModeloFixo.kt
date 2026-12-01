package com.victor.orcamento

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Versão "Impermeabilização": modelo fixo (assets/modelo_imper.jpg, 720 x 1057 px).
 * As coordenadas abaixo são pixels dessa imagem; o PDF é escalado para 595 pt de largura.
 */
object ModeloFixo {
    private const val ARQUIVO = "modelo_imper.jpg"
    private const val LARG_IMG = 720f
    private const val ALT_IMG = 1057f
    const val LARG_PDF = 595
    val ALT_PDF = (LARG_PDF * ALT_IMG / LARG_IMG).toInt()

    // linha de baixo de cada uma das 7 linhas da tabela "Descrição dos Serviços"
    private val FUNDO_LINHAS = listOf(490f, 521f, 551f, 581f, 611f, 641f, 672f)

    private val reFone = Regex("""\(?(\d{2})\)?\s*(9?\s?\d{4}[-\s]?\d{4})""")

    fun desenhar(ctx: Context, c: Canvas, o: Orcamento) {
        val modelo = ctx.assets.open(ARQUIVO).use { BitmapFactory.decodeStream(it) }
        c.save()
        c.scale(LARG_PDF / LARG_IMG, LARG_PDF / LARG_IMG)
        c.drawBitmap(modelo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        modelo.recycle()

        // ---- dados do cliente ----
        val doc = o.documento.trim()
        val tipoDoc = if (doc.count { it.isDigit() } == 11) "CPF" else "CNPJ"
        linha(c, o.cliente + if (doc.isNotBlank()) " / $tipoDoc: $doc" else "", 106f, 693f, 321f, 15f)
        linha(c, o.endereco, 127f, 693f, 346f, 15f)
        linha(c, o.cidade, 105f, 420f, 371f, 15f)
        val fone = reFone.find(o.contato)
        if (fone != null) {
            linha(c, fone.groupValues[1], 486f, 514f, 371f, 14f, centro = true)
            linha(c, fone.groupValues[2].trim(), 538f, 693f, 371f, 15f)
        } else {
            linha(c, o.contato, 538f, 693f, 371f, 15f)
        }
        val hoje = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date()).split("/")
        linha(c, hoje[0], 82f, 121f, 397f, 14f, centro = true)
        linha(c, hoje[1], 138f, 180f, 397f, 14f, centro = true)
        linha(c, hoje[2], 196f, 255f, 397f, 14f, centro = true)

        // ---- condições ----
        val validade = o.validade.filter { it.isDigit() }.ifBlank { o.validade }
        linha(c, validade, 582f, 644f, 961f, 15f, centro = true)
        // forma de pagamento: espaço pequeno; se não couber, vai completa para a tabela
        val pagamento = o.formaPagamento.trim().trimEnd('.')
        val pagamentoCabe = pagamento.isBlank() || cabe(pagamento, 698f - 567f, 15f, 11f)
        linha(c, if (pagamentoCabe) pagamento else "ver acima", 567f, 698f, 984f, 15f)
        linha(c, o.prazo.trim().trimEnd('.'), 546f, 698f, 1007f, 15f)
        linha(c, o.garantia.trim().trimEnd('.'), 564f, 698f, 1030f, 15f)

        // ---- tabela: descrição, itens, observações (e pagamento, se não coube) ----
        val desc = listOfNotNull(o.descricao.trim().ifBlank { null })
        val itens = o.listaItens()
        val extras = buildList {
            if (o.observacoes.isNotBlank()) add("Obs.: " + o.observacoes.trim().replace("\n", " "))
            if (!pagamentoCabe) add("Pagamento: $pagamento")
        }
        val larguraDesc = 538f - 18f
        var tam = 16f
        var linhas = mutableListOf<String>()
        while (true) {
            val p = tinta(tam)
            // 1º: um item por linha; 2º: itens inteiros lado a lado; só então diminui a letra
            linhas = quebrar(desc + itens + extras, p, larguraDesc)
            if (linhas.size <= FUNDO_LINHAS.size) break
            linhas = (quebrar(desc, p, larguraDesc) + agrupar(itens, p, larguraDesc) + quebrar(extras, p, larguraDesc)).toMutableList()
            if (linhas.size <= FUNDO_LINHAS.size || tam <= 11f) break
            tam -= 1f
        }
        if (linhas.size > FUNDO_LINHAS.size) {
            linhas = linhas.take(FUNDO_LINHAS.size).toMutableList().also { it[it.lastIndex] = it.last().trimEnd() + "…" }
        }
        linhas.forEachIndexed { i, s -> c.drawText(s, 18f, FUNDO_LINHAS[i] - 9f, tinta(tam)) }
        // valor total na coluna "Valor (R$)", na primeira linha
        if (o.valor.isNotBlank()) {
            val p = tinta(16f)
            while (p.measureText(o.valor) > 700f - 549f && p.textSize > 8f) p.textSize -= 0.5f
            c.drawText(o.valor, 700f - p.measureText(o.valor), FUNDO_LINHAS[0] - 9f, p)
        }
        c.restore()
    }

    private fun tinta(tam: Float) = Paint().apply {
        isAntiAlias = true; color = Color.BLACK; textSize = tam; typeface = Typeface.DEFAULT
    }

    private fun cabe(s: String, largura: Float, tam: Float, minimo: Float): Boolean {
        val p = tinta(tam)
        while (p.measureText(s) > largura && p.textSize > minimo) p.textSize -= 0.5f
        return p.measureText(s) <= largura
    }

    /** Uma linha só: diminui a letra até caber. */
    private fun linha(c: Canvas, s: String, x0: Float, x1: Float, base: Float, tam: Float, centro: Boolean = false) {
        val t = s.trim()
        if (t.isEmpty()) return
        val p = tinta(tam)
        while (p.measureText(t) > x1 - x0 && p.textSize > 9f) p.textSize -= 0.5f
        val x = if (centro) x0 + (x1 - x0 - p.measureText(t)) / 2 else x0
        c.drawText(t, x, base, p)
    }

    /** Junta itens inteiros na mesma linha ("A  •  B"), sem partir um item entre duas linhas. */
    private fun agrupar(itens: List<String>, p: Paint, largura: Float): List<String> {
        val saida = mutableListOf<String>()
        var atual = ""
        for (item in itens) {
            val teste = if (atual.isEmpty()) item else "$atual  •  $item"
            if (p.measureText(teste) <= largura) { atual = teste; continue }
            if (atual.isNotEmpty()) saida.add(atual)
            if (p.measureText(item) <= largura) atual = item
            else { val q = quebrar(listOf(item), p, largura); saida.addAll(q.dropLast(1)); atual = q.last() }
        }
        if (atual.isNotEmpty()) saida.add(atual)
        return saida
    }

    /** Quebra cada parágrafo em linhas que cabem na largura, sem cortar palavras. */
    private fun quebrar(paragrafos: List<String>, p: Paint, largura: Float): MutableList<String> {
        val saida = mutableListOf<String>()
        for (par in paragrafos) {
            var atual = ""
            for (palavra in par.split(Regex("""\s+"""))) {
                if (palavra.isEmpty()) continue
                val teste = if (atual.isEmpty()) palavra else "$atual $palavra"
                if (p.measureText(teste) <= largura || atual.isEmpty()) atual = teste
                else { saida.add(atual); atual = palavra }
            }
            if (atual.isNotEmpty()) saida.add(atual)
        }
        return saida
    }
}
