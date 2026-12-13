package com.creativeworkbench.writer.core.data

/**
 * 新建设定时预填的字段骨架。
 *
 * 不是表单：内容仍是自由文本，只是把「该写什么」用标题摆出来——
 * 人写得快，AI 也能按标题稳定抽取。字段少而固定，不做自定义字段设计器。
 */
object NoteTemplates {
    fun forKind(kind: String): String = when (kind) {
        NoteKind.CHARACTER -> "身份：\n外貌：\n性格：\n目标：\n秘密：\n持有物：\n关系：\n"
        NoteKind.WORLD -> "规则：\n边界：\n代价：\n常见误解：\n"
        NoteKind.LOCATION -> "所属：\n氛围：\n关键场景：\n"
        NoteKind.ITEM -> "持有者：\n能力：\n代价：\n来历：\n"
        NoteKind.ORGANIZATION -> "目标：\n成员：\n敌对：\n资源：\n"
        else -> ""
    }
}
