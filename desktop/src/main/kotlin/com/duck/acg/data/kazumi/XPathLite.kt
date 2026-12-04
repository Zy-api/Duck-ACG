package com.duck.acg.data.kazumi

import org.jsoup.nodes.Element

/**
 * Kazumi 规则用的精简 XPath。
 *
 * 支持语法：
 *   - `//div`  任意深度后代
 *   - `/div`   直接子元素
 *   - `[N]`    位置谓词：**在同级同标签兄弟中**第 N 个（1 起）—— 与真实 XPath 一致
 *   - `text()` 取文本
 *   - `[@attr='v']` / `[contains(@attr,'v')]`
 *
 * 历史坑：早期版本把 `//div[2]/div[2]` 里的 `[2]` 解释成「所有后代里的第 2 个」，
 * 与真实 XPath「直接子元素中第 2 个」语义不符，导致官方 Kazumi 规则
 * （纯下标 XPath，如 `//div[2]/div[2]/div[2]/div[2]/div`）在本 App 里全部失配。
 */
internal object XPathLite {

    private enum class Axis { CHILD, DESCENDANT }

    private data class Step(
        val axis: Axis,
        val isText: Boolean,
        val name: String,
        val index: Int? = null,
        val attr: String? = null,
        val attrValue: String? = null,
        val attrContains: Boolean = false
    )

    fun select(root: Element, xpath: String): List<Element> {
        val steps = parse(xpath).filter { !it.isText }
        if (steps.isEmpty()) return emptyList()
        return eval(listOf(root), steps)
    }

    fun text(root: Element, xpath: String): String {
        val steps = parse(xpath)
        if (steps.isEmpty()) return root.text().trim()
        val elementSteps = if (steps.last().isText) steps.dropLast(1) else steps
        val nodes = if (elementSteps.isEmpty()) listOf(root) else eval(listOf(root), elementSteps)
        return nodes.joinToString(" ") { it.ownText().ifBlank { it.text() } }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun href(root: Element, xpath: String): String {
        val el = select(root, xpath).firstOrNull() ?: return ""
        val a = if (el.normalName() == "a") el else el.selectFirst("a") ?: el
        return a.absUrl("href").ifBlank { a.attr("href") }.trim()
    }

    private fun eval(context: List<Element>, steps: List<Step>): List<Element> {
        var nodes = context
        for (step in steps) {
            nodes = nodes.flatMap { apply(it, step) }
        }
        return nodes
    }

    /**
     * 执行一步。核心是位置谓词 `[N]` 的语义 —— 必须与真实 XPath 一致：
     *
     *   `//div[4]`  = 所有名为 div、且在「自己的父节点」中作为同标签孩子排第 4 的节点
     *   `//div[4]/div[2]` = 上式结果里，各自「直接孩子」中第 2 个 div
     *
     * 注意：`//` 只是「在整棵子树里找符合条件的节点」，谓词始终相对**父节点**计数，
     * 而不是相对上一次查询结果列表计数。早期实现按结果列表计数，导致官方规则全失配。
     */
    private fun apply(el: Element, step: Step): List<Element> {
        val picked = when (step.axis) {
            // 直接子元素：谓词天然按父节点内的同标签序号计数
            Axis.CHILD -> el.children().filter { matchName(it, step.name) }.nthSibling(step.index)
            // 任意深度后代：逐个子节点递归，谓词在各自的父节点内计数
            Axis.DESCENDANT -> descendants(el, step)
        }
        return picked.filter { matchPred(it, step) }
    }

    /** 后代轴 + 位置谓词：遍历子树，在每一层父节点内按同标签序号取第 N 个。 */
    private fun descendants(root: Element, step: Step): List<Element> {
        val out = ArrayList<Element>()
        collect(root, step, out)
        return out
    }

    private fun collect(parent: Element, step: Step, out: MutableList<Element>) {
        // 先按父节点分组计数：只有同标签孩子才参与序号
        val sameTag = parent.children().filter { matchName(it, step.name) }
        if (step.index != null) {
            sameTag.getOrNull(step.index - 1)?.let { out += it }
        } else {
            out += sameTag
        }
        // 再往更深层递归
        parent.children().forEach { collect(it, step, out) }
    }

    /** 位置谓词为 null 时原样返回；否则取第 N 个（N 从 1 起）。 */
    private fun List<Element>.nthSibling(index: Int?): List<Element> {
        if (index == null) return this
        return getOrNull(index - 1)?.let { listOf(it) } ?: emptyList()
    }

    private fun matchName(el: Element, name: String): Boolean {
        if (name == "*") return true
        return el.normalName() == name.lowercase()
    }

    private fun matchPred(el: Element, step: Step): Boolean {
        val attr = step.attr ?: return true
        val actual = el.attr(attr)
        val expect = step.attrValue.orEmpty()
        return if (step.attrContains) actual.contains(expect) else actual == expect
    }

    private fun parse(xpath: String): List<Step> {
        val s = xpath.trim()
        if (s.isEmpty()) return emptyList()
        val steps = mutableListOf<Step>()
        var i = 0
        var axis = Axis.DESCENDANT
        if (s.startsWith("//")) {
            i = 2
            axis = Axis.DESCENDANT
        } else if (s.startsWith("/")) {
            i = 1
            axis = Axis.CHILD
        }
        while (i < s.length) {
            if (s.startsWith("//", i)) {
                axis = Axis.DESCENDANT
                i += 2
                continue
            }
            if (s[i] == '/') {
                axis = Axis.CHILD
                i += 1
                continue
            }
            val start = i
            while (i < s.length && s[i] != '/' && s[i] != '[') i++
            val rawName = s.substring(start, i)
            var index: Int? = null
            var attr: String? = null
            var attrValue: String? = null
            var contains = false
            if (i < s.length && s[i] == '[') {
                val close = s.indexOf(']', i)
                if (close < 0) break
                val pred = s.substring(i + 1, close).trim()
                i = close + 1
                val asInt = pred.toIntOrNull()
                when {
                    asInt != null -> index = asInt
                    pred.startsWith("contains(") -> {
                        val m = CONTAINS.find(pred)
                        if (m != null) {
                            attr = m.groupValues[1].trim()
                            attrValue = m.groupValues[2]
                            contains = true
                        }
                    }
                    pred.startsWith("@") -> {
                        val m = ATTR_EQ.find(pred)
                        if (m != null) {
                            attr = m.groupValues[1].trim()
                            attrValue = m.groupValues[2]
                        }
                    }
                }
            }
            val isText = rawName == "text()"
            steps += Step(
                axis = axis,
                isText = isText,
                name = if (isText) "text" else rawName.ifBlank { "*" },
                index = index,
                attr = attr,
                attrValue = attrValue,
                attrContains = contains
            )
            axis = Axis.CHILD
        }
        return steps
    }

    private val CONTAINS =
        Regex("""contains\(\s*@([^,]+)\s*,\s*['"]([^'"]*)['"]\s*\)""")
    private val ATTR_EQ =
        Regex("""@([^=]+)=\s*['"]([^'"]*)['"]""")
}
