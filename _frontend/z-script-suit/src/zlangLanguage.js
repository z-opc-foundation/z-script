import { registerLanguage, getLanguage } from '@yuku123/z-frontend-common/code'

/**
 * 注册 ZLang 编辑器语言：复用同一 frontend-common/code 包内置的 javascript 高亮支持
 * （不引入外部 @codemirror/*，避免多实例 state 冲突；ZLang 语法与 JS 字面量/控制流高度重合）。
 */
let registered = false

export function ensureZlangLanguage() {
    if (registered) return
    registered = true
    const js = getLanguage('javascript')
    registerLanguage('zlang', {
        support: js?.support,
        aliases: ['zs', 'zscript'],
    })
}
