import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Button, Dropdown, Input, Modal, Select, Spin, Tooltip, message } from 'antd'
import {
    BugOutlined,
    CaretRightOutlined,
    CheckCircleFilled,
    CloseCircleFilled,
    CloseOutlined,
    CodeOutlined,
    DeleteOutlined,
    DownOutlined,
    ExclamationCircleFilled,
    FileAddOutlined,
    FileTextOutlined,
    FolderOpenOutlined,
    FolderOutlined,
    MinusOutlined,
    PlusOutlined,
    ReloadOutlined,
    SaveOutlined,
    SearchOutlined,
} from '@ant-design/icons'
import { ZCodeEditor } from '@yuku123/z-frontend-common/code'
import { ensureZlangLanguage } from './zlangLanguage'
import { at } from './routes-base'
import './ide.css'

ensureZlangLanguage()

const API_ROOT = `${import.meta.env.BASE_URL}api/script/project`
const AK_STORAGE = 'z-script-console-api-key'
const PROJECT_STORAGE = 'z-script-ide-project'

class ApiError extends Error {
    constructor(message, status, data) {
        super(message)
        this.status = status
        this.data = data
    }
}

async function apiFetch(path, init = {}) {
    const headers = { 'Content-Type': 'application/json', ...(init.headers || {}) }
    const ak = localStorage.getItem(AK_STORAGE)
    if (ak) headers['X-Api-Key'] = ak
    let res
    try {
        res = await fetch(`${API_ROOT}${path}`, { ...init, headers })
    } catch (e) {
        throw new ApiError(`无法连接脚本服务：${e.message}`, 0)
    }
    let body = null
    try {
        body = await res.json()
    } catch {
        body = null
    }
    if (!res.ok) {
        throw new ApiError((body && (body.msg || body.message)) || `请求失败 (${res.status})`, res.status, body && body.data)
    }
    if (body && body.success === false) {
        const status = body.code && Number(body.code) >= 400 ? Number(body.code) : 400
        throw new ApiError(body.msg || body.message || '请求失败', status, body.data)
    }
    if (body && typeof body === 'object' && 'data' in body) return body.data
    return body
}

const TEMPLATES = {
    demo: {
        label: '多文件示例',
        desc: 'main + lib 模块，import/export 与入口函数',
        entrySpec: 'main.zs#main',
        files: {
            'main.zs': `// ZScript 多文件工程入口
import { greet } from greeting
import { sumTo } from calculator

fn main(name) {
  who = name ?? "ZScript"
  total = sumTo(10)
  messageText = greet(who)
  print(messageText)
  print("sum(1..10) = " + total)
  return messageText + " / total=" + total
}
`,
            'lib/greeting.zs': `export fn greet(name) {
  return "Hello, " + name + "! Welcome to ZScript project."
}
`,
            'lib/calculator.zs': `export fn sumTo(n) {
  total = 0
  i = 1
  while i <= n {
    total += i
    i += 1
  }
  return total
}

export fn fib(n) {
  if n <= 1 {
    return n
  }
  return fib(n - 1) + fib(n - 2)
}
`,
        },
    },
    blank: {
        label: '入口函数工程',
        desc: '单文件 main.zs，含 main 入口函数',
        entrySpec: 'main.zs#main',
        files: {
            'main.zs': `fn main() {
  print("hello from main")
  return "ok"
}
`,
        },
    },
    single: {
        label: '顶层脚本',
        desc: 'python 风格顶层脚本，无入口函数',
        entrySpec: 'main.zs',
        files: {
            'main.zs': `// 顶层脚本：按顺序执行
print("hello zscript")
1 + 1
`,
        },
    },
}

const FILE_TEMPLATES = {
    function: { label: '函数模块', source: `// 新模块
export fn helper(x) {
  return x
}
` },
    main: { label: '入口 main', source: `fn main() {
  print("hello from main")
  return "ok"
}
` },
    blank: { label: '空文件', source: '' },
}

const FUNCTION_RE = /(?:^|\n)\s*(?:export\s+)?fn\s+([A-Za-z_]\w*)\s*\(([^)\n]*)\)/g

function scanFunctions(files) {
    const out = []
    for (const [path, source] of Object.entries(files || {})) {
        const fns = []
        let m
        FUNCTION_RE.lastIndex = 0
        const text = String(source || '')
        while ((m = FUNCTION_RE.exec(text)) !== null) {
            fns.push({ name: m[1], params: m[2].trim() })
        }
        out.push({ path, fns })
    }
    return out
}

function computeDefaultEntry(files) {
    const scanned = scanFunctions(files)
    const mainFile = scanned.find((s) => s.path === 'main.zs')
    if (mainFile && mainFile.fns.some((f) => f.name === 'main')) return 'main.zs#main'
    for (const s of scanned) {
        if (s.fns.some((f) => f.name === 'main')) return `${s.path}#main`
    }
    if (mainFile) {
        if (mainFile.fns.length > 0) return `${mainFile.path}#${mainFile.fns[0].name}`
        return mainFile.path
    }
    if (scanned.length > 0) {
        const first = scanned[0]
        return first.fns.length > 0 ? `${first.path}#${first.fns[0].name}` : first.path
    }
    return null
}

function buildTree(files, filter) {
    const root = { name: '', path: '', dirs: new Map(), files: [] }
    const keyword = (filter || '').trim().toLowerCase()
    for (const path of Object.keys(files).sort()) {
        if (keyword && !path.toLowerCase().includes(keyword)) continue
        const parts = path.split('/')
        let node = root
        let acc = ''
        for (let i = 0; i < parts.length - 1; i += 1) {
            acc = acc ? `${acc}/${parts[i]}` : parts[i]
            if (!node.dirs.has(parts[i])) {
                node.dirs.set(parts[i], { name: parts[i], path: acc, dirs: new Map(), files: [] })
            }
            node = node.dirs.get(parts[i])
        }
        node.files.push({ name: parts[parts.length - 1], path })
    }
    return root
}

function prettyValue(v) {
    if (v === null || v === undefined) return 'null'
    if (typeof v === 'string') return v
    if (typeof v === 'object') {
        try {
            return JSON.stringify(v, null, 2)
        } catch {
            return String(v)
        }
    }
    return String(v)
}

function normalizeNewPath(raw) {
    let p = String(raw || '').trim().replace(/\\/g, '/')
    while (p.startsWith('./')) p = p.slice(2)
    while (p.startsWith('/')) p = p.slice(1)
    if (!p) return ''
    if (!p.endsWith('.zs') && !p.endsWith('.zlang')) p = `${p}.zs`
    return p
}

function validateNewPath(path) {
    if (!path) return '请填写文件路径'
    for (const seg of path.split('/')) {
        if (!seg || seg === '.' || seg === '..') return `非法路径：${path}`
    }
    if (!path.endsWith('.zs') && !path.endsWith('.zlang')) return '仅支持 .zs / .zlang 文件'
    return null
}

function parseArgs(raw) {
    const text = String(raw || '').trim()
    if (!text) return []
    if (text.startsWith('[')) {
        try {
            const parsed = JSON.parse(text)
            if (Array.isArray(parsed)) return parsed
        } catch {
            /* fallthrough to comma split */
        }
    }
    return text.split(',').map((part) => {
        const t = part.trim()
        if (t === 'true') return true
        if (t === 'false') return false
        if (t === 'null') return null
        if (t !== '' && !Number.isNaN(Number(t)) && /^-?\d+(\.\d+)?$/.test(t)) return Number(t)
        return t.replace(/^["']|["']$/g, '')
    })
}

const LEVEL_LABEL = { info: 'INFO', warn: 'WARN', error: 'ERROR', debug: 'DEBUG' }

export default function IdePage() {
    const [projects, setProjects] = useState([])
    const [activeCode, setActiveCode] = useState(null)
    const [project, setProject] = useState(null)
    const [saved, setSaved] = useState({})
    const [contents, setContents] = useState({})
    const [openTabs, setOpenTabs] = useState([])
    const [activePath, setActivePath] = useState(null)
    const [collapsed, setCollapsed] = useState({})
    const [filter, setFilter] = useState('')
    const [analysis, setAnalysis] = useState(null)
    const [runState, setRunState] = useState(null)
    const [bottomTab, setBottomTab] = useState('run')
    const [bottomOpen, setBottomOpen] = useState(false)
    const [loading, setLoading] = useState(true)
    const [running, setRunning] = useState(false)
    const [saving, setSaving] = useState(false)
    const [error, setError] = useState(null)
    const [authRequired, setAuthRequired] = useState(false)
    const [apiKeyInput, setApiKeyInput] = useState('')
    const [newProjectOpen, setNewProjectOpen] = useState(false)
    const [newProject, setNewProject] = useState({ projectName: '', projectCode: '', description: '', template: 'demo' })
    const [creating, setCreating] = useState(false)
    const [newFileOpen, setNewFileOpen] = useState(false)
    const [newFile, setNewFile] = useState({ path: '', template: 'function' })
    const [runEntry, setRunEntry] = useState('')
    const [runArgs, setRunArgs] = useState('')
    const runEntryRef = useRef('')
    const activePathRef = useRef(null)
    const dirtyRef = useRef([])

    runEntryRef.current = runEntry
    activePathRef.current = activePath

    const dirtyPaths = useMemo(
        () => Object.keys(contents).filter((p) => saved[p] !== contents[p]),
        [contents, saved],
    )
    dirtyRef.current = dirtyPaths

    const entryScriptPath = (runEntry || project?.entrySpec || '').split('#')[0]

    const entryOptionGroups = useMemo(() => {
        const scanned = scanFunctions(contents)
        const groups = []
        for (const item of scanned) {
            const opts = [{ value: item.path, label: `${item.path}（顶层脚本）` }]
            const sorted = [...item.fns].sort((a, b) => (a.name === 'main' ? -1 : b.name === 'main' ? 1 : 0))
            for (const fn of sorted) {
                opts.push({
                    value: `${item.path}#${fn.name}`,
                    label: `${item.path}#${fn.name}(${fn.params})`,
                })
            }
            groups.push({ label: item.path, options: opts })
        }
        if (runEntry && !groups.some((g) => g.options.some((o) => o.value === runEntry))) {
            groups.push({ label: '当前入口', options: [{ value: runEntry, label: runEntry }] })
        }
        return groups
    }, [contents, runEntry])

    const diagnostics = useMemo(() => {
        const items = []
        const seen = new Set()
        const push = (d) => {
            if (!d) return
            const key = `${d.script}|${d.line}|${d.code}|${d.message}`
            if (seen.has(key)) return
            seen.add(key)
            items.push(d)
        }
        if (analysis && analysis.success === false && Array.isArray(analysis.diagnostics)) analysis.diagnostics.forEach(push)
        if (runState && runState.success === false && Array.isArray(runState.diagnostics)) runState.diagnostics.forEach(push)
        return items
    }, [analysis, runState])

    const tree = useMemo(() => buildTree(contents, filter), [contents, filter])

    const handleError = useCallback((e, fallback) => {
        if (e instanceof ApiError && e.status === 401) {
            setAuthRequired(true)
            setError('需要 API Key 才能访问工程工作台')
            return
        }
        setError(e.message || fallback || '操作失败')
        message.error(e.message || fallback || '操作失败')
    }, [])

    const applyDetail = useCallback((detail) => {
        const proj = detail?.project || null
        const files = detail?.files || {}
        const entry = proj?.entrySpec || computeDefaultEntry(files)
        setProject(proj)
        setSaved({ ...files })
        setContents({ ...files })
        setAnalysis(detail?.analysis || null)
        setRunEntry(entry || '')
        setRunState(null)
        setBottomOpen(detail?.analysis?.success === false)
        setBottomTab(detail?.analysis?.success === false ? 'problems' : 'run')
        const paths = Object.keys(files)
        const initial = entry && files[entry.split('#')[0]] != null
            ? entry.split('#')[0]
            : (files['main.zs'] != null ? 'main.zs' : paths[0] || null)
        setActivePath(initial)
        setOpenTabs(initial ? [initial] : [])
        setCollapsed({})
        setFilter('')
        if (proj?.projectCode) localStorage.setItem(PROJECT_STORAGE, proj.projectCode)
    }, [])

    const openProject = useCallback(async (code, { silent } = {}) => {
        if (!code) return
        setLoading(true)
        setError(null)
        try {
            const detail = await apiFetch(`/${encodeURIComponent(code)}`)
            setActiveCode(code)
            applyDetail(detail)
            setAuthRequired(false)
        } catch (e) {
            if (!silent) handleError(e, '打开工程失败')
            else if (e instanceof ApiError && e.status === 401) setAuthRequired(true)
        } finally {
            setLoading(false)
        }
    }, [applyDetail, handleError])

    const loadProjects = useCallback(async (preferCode) => {
        setLoading(true)
        setError(null)
        try {
            const list = await apiFetch('/list')
            const items = Array.isArray(list) ? list : []
            setProjects(items)
            setAuthRequired(false)
            const stored = preferCode || localStorage.getItem(PROJECT_STORAGE)
            const target = items.find((p) => p.projectCode === stored) || items[0]
            if (target) {
                await openProject(target.projectCode, { silent: true })
            } else {
                setActiveCode(null)
                setProject(null)
                setSaved({})
                setContents({})
                setOpenTabs([])
                setActivePath(null)
                setAnalysis(null)
                setRunState(null)
                setRunEntry('')
                setBottomOpen(false)
                setLoading(false)
            }
        } catch (e) {
            setLoading(false)
            if (e instanceof ApiError && e.status === 401) {
                setAuthRequired(true)
                setError('需要 API Key 才能访问工程工作台')
            } else {
                setError(e.message || '加载工程列表失败')
            }
        }
    }, [openProject])

    useEffect(() => {
        loadProjects()
    }, [loadProjects])

    const saveProject = useCallback(async ({ silent } = {}) => {
        const code = activeCode || project?.projectCode
        if (!code) return false
        setSaving(true)
        try {
            const detail = await apiFetch(`/${encodeURIComponent(code)}`, {
                method: 'PUT',
                body: JSON.stringify({ files: contents, entrySpec: runEntry || null }),
            })
            const proj = detail?.project || null
            const files = detail?.files || contents
            setSaved({ ...files })
            setContents((prev) => ({ ...files, ...prev }))
            setProject(proj)
            setAnalysis(detail?.analysis || null)
            if (proj) setProjects((list) => list.map((p) => (p.projectCode === proj.projectCode ? proj : p)))
            if (!silent) message.success('已保存')
            return true
        } catch (e) {
            handleError(e, '保存失败')
            return false
        } finally {
            setSaving(false)
        }
    }, [activeCode, project, contents, runEntry, handleError])

    const handleRun = useCallback(async () => {
        const code = activeCode || project?.projectCode
        if (!code || running) return
        if (dirtyRef.current.length > 0) {
            const ok = await saveProject({ silent: true })
            if (!ok) return
        }
        setRunning(true)
        setRunState(null)
        setBottomOpen(true)
        setBottomTab('run')
        try {
            const args = parseArgs(runArgs)
            const result = await apiFetch(`/${encodeURIComponent(code)}/run`, {
                method: 'POST',
                body: JSON.stringify({ entrySpec: runEntryRef.current || null, args }),
            })
            setRunState(result)
            if (result && result.success === false) {
                setBottomTab(result.phase === 'compile' ? 'problems' : 'run')
                message.error(`运行失败：${result.errorMessage || result.errorCode || '未知错误'}`)
            } else {
                message.success(`运行完成，耗时 ${result?.durationMs ?? 0} ms`)
            }
        } catch (e) {
            handleError(e, '运行失败')
        } finally {
            setRunning(false)
        }
    }, [activeCode, project, running, saveProject, runArgs, handleError])

    const openFile = useCallback((path) => {
        if (contents[path] == null) return
        setActivePath(path)
        setOpenTabs((tabs) => (tabs.includes(path) ? tabs : [...tabs, path]))
    }, [contents])

    const closeTab = useCallback((path) => {
        setOpenTabs((tabs) => {
            const idx = tabs.indexOf(path)
            const next = tabs.filter((t) => t !== path)
            if (activePathRef.current === path) {
                setActivePath(next[Math.min(idx, next.length - 1)] || null)
            }
            return next
        })
    }, [])

    const switchProject = useCallback((code) => {
        if (!code || code === activeCode) return
        if (dirtyRef.current.length > 0) {
            Modal.confirm({
                title: '有未保存的修改',
                content: `当前工程有 ${dirtyRef.current.length} 个文件未保存，切换工程将丢弃这些修改。`,
                okText: '丢弃并切换',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onOk: () => openProject(code),
            })
            return
        }
        openProject(code)
    }, [activeCode, openProject])

    const refreshProject = useCallback(() => {
        if (!activeCode) return
        if (dirtyRef.current.length > 0) {
            Modal.confirm({
                title: '重新加载工程',
                content: `有 ${dirtyRef.current.length} 个文件未保存，重新加载将丢弃这些修改。`,
                okText: '重新加载',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onOk: () => openProject(activeCode),
            })
            return
        }
        openProject(activeCode)
    }, [activeCode, openProject])

    const createNewFile = useCallback(() => {
        const path = normalizeNewPath(newFile.path)
        const invalid = validateNewPath(path)
        if (invalid) {
            message.warning(invalid)
            return
        }
        if (contents[path] != null) {
            message.warning(`文件已存在：${path}`)
            setNewFileOpen(false)
            openFile(path)
            setNewFile({ path: '', template: 'function' })
            return
        }
        const source = FILE_TEMPLATES[newFile.template]?.source || ''
        setContents((prev) => ({ ...prev, [path]: source }))
        setOpenTabs((tabs) => (tabs.includes(path) ? tabs : [...tabs, path]))
        setActivePath(path)
        setNewFileOpen(false)
        setNewFile({ path: '', template: 'function' })
        message.info(`已创建 ${path}，⌘S 保存到工程`)
    }, [newFile, contents, openFile])

    const deleteFile = useCallback((path) => {
        if (saved[path] === contents[path]) {
            Modal.confirm({
                title: '删除文件',
                content: `确认从工程中删除 ${path}？`,
                okText: '删除',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onOk: async () => {
                    try {
                        const detail = await apiFetch(`/${encodeURIComponent(activeCode)}/file?path=${encodeURIComponent(path)}`, { method: 'DELETE' })
                        const files = detail?.files || {}
                        setSaved({ ...files })
                        setContents({ ...files })
                        setAnalysis(detail?.analysis || null)
                        if (detail?.project) {
                            setProject(detail.project)
                            setProjects((list) => list.map((p) => (p.projectCode === detail.project.projectCode ? detail.project : p)))
                        }
                        setOpenTabs((tabs) => tabs.filter((t) => t !== path))
                        if (activePathRef.current === path) {
                            const rest = Object.keys(files)
                            const next = rest.includes('main.zs') ? 'main.zs' : rest[0] || null
                            setActivePath(next)
                            if (next) setOpenTabs((tabs) => (tabs.includes(next) ? tabs : [...tabs, next]))
                        }
                        if (runEntryRef.current && runEntryRef.current.split('#')[0] === path) {
                            const fallback = detail?.project?.entrySpec || computeDefaultEntry(files) || ''
                            setRunEntry(fallback)
                        }
                        message.success(`已删除 ${path}`)
                    } catch (e) {
                        handleError(e, '删除文件失败')
                    }
                },
            })
            return
        }
        setContents((prev) => {
            const next = { ...prev }
            delete next[path]
            return next
        })
        setOpenTabs((tabs) => tabs.filter((t) => t !== path))
        if (activePathRef.current === path) {
            const rest = Object.keys(contents).filter((p) => p !== path)
            setActivePath(rest[0] || null)
        }
    }, [activeCode, saved, contents, handleError])

    const openNewProjectModal = useCallback(() => {
        setNewProject({ projectName: '', projectCode: '', description: '', template: 'demo' })
        setNewProjectOpen(true)
    }, [])

    const createProject = useCallback(async () => {
        const template = TEMPLATES[newProject.template] || TEMPLATES.demo
        const body = {
            projectName: newProject.projectName.trim() || '未命名工程',
            projectCode: newProject.projectCode.trim() || undefined,
            description: newProject.description.trim() || template.desc,
            entrySpec: template.entrySpec,
            files: template.files,
        }
        setCreating(true)
        try {
            const detail = await apiFetch('', { method: 'POST', body: JSON.stringify(body) })
            const proj = detail?.project
            if (proj) {
                setProjects((list) => [proj, ...list.filter((p) => p.projectCode !== proj.projectCode)])
                setActiveCode(proj.projectCode)
                applyDetail(detail)
                setNewProjectOpen(false)
                message.success(`工程 ${proj.projectName} 已创建`)
            }
        } catch (e) {
            handleError(e, '创建工程失败')
        } finally {
            setCreating(false)
        }
    }, [newProject, applyDetail, handleError])

    const deleteProject = useCallback(() => {
        if (!activeCode) return
        Modal.confirm({
            title: '删除工程',
            content: `确认删除工程「${project?.projectName || activeCode}」？该操作为逻辑删除。`,
            okText: '删除',
            cancelText: '取消',
            okButtonProps: { danger: true },
            onOk: async () => {
                try {
                    await apiFetch(`/${encodeURIComponent(activeCode)}`, { method: 'DELETE' })
                    const rest = projects.filter((p) => p.projectCode !== activeCode)
                    setProjects(rest)
                    localStorage.removeItem(PROJECT_STORAGE)
                    if (rest.length > 0) {
                        await openProject(rest[0].projectCode, { silent: true })
                    } else {
                        setActiveCode(null)
                        setProject(null)
                        setSaved({})
                        setContents({})
                        setOpenTabs([])
                        setActivePath(null)
                        setAnalysis(null)
                        setRunState(null)
                        setRunEntry('')
                        setBottomOpen(false)
                    }
                    message.success('工程已删除')
                } catch (e) {
                    handleError(e, '删除工程失败')
                }
            },
        })
    }, [activeCode, project, projects, openProject, handleError])

    const saveApiKey = useCallback(() => {
        const key = apiKeyInput.trim()
        if (!key) {
            message.warning('请输入 API Key')
            return
        }
        localStorage.setItem(AK_STORAGE, key)
        setApiKeyInput('')
        setAuthRequired(false)
        loadProjects(activeCode || undefined)
    }, [apiKeyInput, loadProjects, activeCode])

    useEffect(() => {
        const onKeyDown = (e) => {
            const mod = e.metaKey || e.ctrlKey
            if (!mod) return
            if (e.key === 's' || e.key === 'S') {
                e.preventDefault()
                if (dirtyRef.current.length > 0) saveProject()
            } else if (e.key === 'Enter') {
                e.preventDefault()
                handleRun()
            }
        }
        window.addEventListener('keydown', onKeyDown)
        return () => window.removeEventListener('keydown', onKeyDown)
    }, [saveProject, handleRun])

    const toggleFolder = useCallback((path) => {
        setCollapsed((prev) => ({ ...prev, [path]: !prev[path] }))
    }, [])

    const openLocation = useCallback((script, line) => {
        if (!script || contents[script] == null) return
        openFile(script)
    }, [contents, openFile])

    const projectMenuItems = projects.length === 0
        ? [{ key: '__empty', label: '暂无工程，点击 + 新建', disabled: true }]
        : projects.map((p) => ({
            key: p.projectCode,
            label: (
                <div className="zide-proj-option">
                    <span className="zide-proj-option-name">{p.projectName}</span>
                    <span className="zide-proj-option-meta">{p.projectCode} · {p.fileCount ?? 0} 文件</span>
                </div>
            ),
        }))

    const editorValue = activePath != null ? contents[activePath] : undefined
    const activeDirty = activePath != null && saved[activePath] !== contents[activePath]

    const renderTree = (node, depth) => {
        const rows = []
        const dirs = [...node.dirs.values()].sort((a, b) => a.name.localeCompare(b.name))
        const files = [...node.files].sort((a, b) => a.name.localeCompare(b.name))
        const filtering = filter.trim().length > 0
        for (const dir of dirs) {
            const isCollapsed = !filtering && collapsed[dir.path]
            rows.push(
                <div
                    key={`d:${dir.path}`}
                    className="zide-row zide-row-folder"
                    style={{ paddingLeft: 10 + depth * 14 }}
                    onClick={() => toggleFolder(dir.path)}
                >
                    <CaretRightOutlined className={`zide-chevron ${isCollapsed ? '' : 'open'}`} />
                    {isCollapsed ? <FolderOutlined className="zide-folder-icon" /> : <FolderOpenOutlined className="zide-folder-icon" />}
                    <span className="zide-row-name">{dir.name}</span>
                </div>,
            )
            if (!isCollapsed) rows.push(...renderTree(dir, depth + 1))
        }
        for (const file of files) {
            const dirty = saved[file.path] !== contents[file.path]
            const active = activePath === file.path
            const isEntry = entryScriptPath === file.path
            rows.push(
                <div
                    key={`f:${file.path}`}
                    className={`zide-row zide-row-file ${active ? 'active' : ''}`}
                    style={{ paddingLeft: 24 + depth * 14 }}
                    onClick={() => openFile(file.path)}
                    title={file.path}
                >
                    <FileTextOutlined className="zide-file-icon" />
                    <span className="zide-row-name">{file.name}</span>
                    {isEntry && <span className="zide-entry-tag">入口</span>}
                    {dirty && <span className="zide-dirty-dot" title="未保存" />}
                    <button
                        type="button"
                        className="zide-row-del"
                        title="删除文件"
                        onClick={(e) => { e.stopPropagation(); deleteFile(file.path) }}
                    >
                        <DeleteOutlined />
                    </button>
                </div>,
            )
        }
        return rows
    }

    const runSuccess = runState && runState.success !== false
    const hasLogs = runState && Array.isArray(runState.logs) && runState.logs.length > 0

    return (
        <div className="zide-root">
            <div className="zide-toolbar">
                <Dropdown
                    menu={{ items: projectMenuItems, onClick: ({ key }) => { if (key !== '__empty') switchProject(key) } }}
                    trigger={['click']}
                >
                    <button type="button" className="zide-project-switch" title="切换工程">
                        <FolderOpenOutlined />
                        <span className="zide-project-name">{project?.projectName || '选择工程'}</span>
                        <DownOutlined style={{ fontSize: 10 }} />
                    </button>
                </Dropdown>
                <Tooltip title="新建工程">
                    <button type="button" className="zide-tool-btn" onClick={openNewProjectModal}>
                        <PlusOutlined />
                    </button>
                </Tooltip>
                <Tooltip title="删除当前工程">
                    <button type="button" className="zide-tool-btn" disabled={!activeCode} onClick={deleteProject}>
                        <DeleteOutlined />
                    </button>
                </Tooltip>
                <span className="zide-tool-sep" />
                <Tooltip title="保存 (⌘S)">
                    <button
                        type="button"
                        className="zide-tool-btn zide-tool-save"
                        disabled={!activeCode || saving || dirtyPaths.length === 0}
                        onClick={() => saveProject()}
                    >
                        {saving ? <Spin size="small" /> : <SaveOutlined />}
                        <span>保存</span>
                        {dirtyPaths.length > 0 && <span className="zide-save-count">{dirtyPaths.length}</span>}
                    </button>
                </Tooltip>
                <span className="zide-tool-sep" />
                <span className="zide-run-label">运行</span>
                <Select
                    className="zide-run-select"
                    classNames={{ popup: { root: "zide-run-dropdown" } }}
                    size="small"
                    value={runEntry || undefined}
                    placeholder="选择入口"
                    options={entryOptionGroups}
                    onChange={(v) => setRunEntry(v || '')}
                    disabled={!activeCode}
                    showSearch
                    optionFilterProp="label"
                    popupMatchSelectWidth={false}
                />
                <Input
                    className="zide-args-input"
                    size="small"
                    value={runArgs}
                    onChange={(e) => setRunArgs(e.target.value)}
                    onPressEnter={handleRun}
                    placeholder='参数，如 ZScript 或 ["a", 1]'
                    disabled={!activeCode}
                />
                <button
                    type="button"
                    className="zide-run-btn"
                    disabled={!activeCode || running || saving}
                    onClick={handleRun}
                    title="运行 (⌘↵)"
                >
                    {running ? <Spin size="small" /> : <CaretRightOutlined />}
                    <span>{running ? '运行中' : '运行'}</span>
                    <kbd className="zide-run-kbd">⌘↵</kbd>
                </button>
                <span className="zide-toolbar-spacer" />
                <Tooltip title="重新加载工程">
                    <button type="button" className="zide-tool-btn" disabled={!activeCode || loading} onClick={refreshProject}>
                        <ReloadOutlined />
                    </button>
                </Tooltip>
            </div>

            <div className="zide-body">
                <div className="zide-activity">
                    <Tooltip title="资源管理器" placement="right">
                        <button type="button" className="zide-activity-btn active">
                            <FolderOpenOutlined />
                        </button>
                    </Tooltip>
                    <Tooltip title="问题" placement="right">
                        <button
                            type="button"
                            className={`zide-activity-btn ${bottomOpen && bottomTab === 'problems' ? 'active' : ''}`}
                            onClick={() => { setBottomTab('problems'); setBottomOpen(true) }}
                        >
                            <BugOutlined />
                            {diagnostics.length > 0 && <span className="zide-activity-badge">{diagnostics.length}</span>}
                        </button>
                    </Tooltip>
                    <Tooltip title="运行与输出" placement="right">
                        <button
                            type="button"
                            className={`zide-activity-btn ${bottomOpen && bottomTab === 'run' ? 'active' : ''}`}
                            onClick={() => { setBottomTab('run'); setBottomOpen(true) }}
                        >
                            <CodeOutlined />
                        </button>
                    </Tooltip>
                </div>

                <div className="zide-explorer">
                    <div className="zide-explorer-head">
                        <span className="zide-explorer-title">PROJECT</span>
                        <span className="zide-explorer-actions">
                            <Tooltip title="新建文件">
                                <button type="button" className="zide-icon-btn" disabled={!activeCode} onClick={() => setNewFileOpen(true)}>
                                    <FileAddOutlined />
                                </button>
                            </Tooltip>
                            <Tooltip title="重新加载">
                                <button type="button" className="zide-icon-btn" disabled={!activeCode} onClick={refreshProject}>
                                    <ReloadOutlined />
                                </button>
                            </Tooltip>
                        </span>
                    </div>
                    <div className="zide-explorer-project" title={project?.projectCode || ''}>
                        {project?.projectName || '未打开工程'}
                    </div>
                    <div className="zide-search">
                        <SearchOutlined />
                        <input
                            value={filter}
                            onChange={(e) => setFilter(e.target.value)}
                            placeholder="按文件名过滤"
                            spellCheck={false}
                        />
                    </div>
                    <div className="zide-tree">
                        {Object.keys(contents).length === 0 ? (
                            <div className="zide-tree-empty">
                                {activeCode ? '工程内暂无文件' : '尚未打开任何工程'}
                            </div>
                        ) : (
                            renderTree(tree, 0)
                        )}
                    </div>
                    <div className="zide-project-desc">
                        {project?.description || 'IDEA 风格多文件 ZLang 工程工作台'}
                    </div>
                </div>

                <div className="zide-main">
                    <div className="zide-tabs">
                        {openTabs.map((path) => {
                            const name = path.split('/').pop()
                            const dirty = saved[path] !== contents[path]
                            return (
                                <div
                                    key={path}
                                    className={`zide-tab ${activePath === path ? 'active' : ''}`}
                                    onClick={() => setActivePath(path)}
                                    title={path}
                                >
                                    <FileTextOutlined className="zide-tab-icon" />
                                    <span className="zide-tab-name">{name}</span>
                                    {dirty && <span className="zide-tab-dot" />}
                                    <button
                                        type="button"
                                        className="zide-tab-close"
                                        onClick={(e) => { e.stopPropagation(); closeTab(path) }}
                                    >
                                        <CloseOutlined />
                                    </button>
                                </div>
                            )
                        })}
                    </div>

                    <div className="zide-breadcrumb">
                        <span className="crumb">{project?.projectName || 'ZScript'}</span>
                        {activePath ? activePath.split('/').map((seg, idx, arr) => (
                            <React.Fragment key={`${seg}:${idx}`}>
                                <span className="sep">/</span>
                                <span className={idx === arr.length - 1 ? 'crumb-active' : 'crumb'}>{seg}</span>
                            </React.Fragment>
                        )) : <><span className="sep">/</span><span className="crumb">未打开文件</span></>}
                        <span className="zide-breadcrumb-right">
                            {analysis && (
                                <span className={`zide-pill ${analysis.success ? 'ok' : 'err'}`}>
                                    {analysis.success ? '编译通过' : '编译错误'}
                                </span>
                            )}
                            {activeDirty ? (
                                <span className="zide-pill warn">未保存</span>
                            ) : (
                                activePath && <span className="zide-pill ok">已保存</span>
                            )}
                        </span>
                    </div>

                    {activePath && editorValue !== undefined ? (
                        <div className="zide-editor-wrap">
                            <ZCodeEditor
                                key={`${activeCode || 'none'}:${activePath}`}
                                value={editorValue}
                                onChange={(v) => setContents((prev) => ({ ...prev, [activePath]: v }))}
                                language="zlang"
                                height="100%"
                                dark
                                style={{ border: 'none', borderRadius: 0, height: '100%', background: '#1e1f22' }}
                            />
                        </div>
                    ) : (
                        <div className="zide-welcome">
                            {loading ? (
                                <Spin size="large" />
                            ) : error ? (
                                <div className="zide-welcome-card">
                                    <CloseCircleFilled style={{ fontSize: 36, color: '#f75464' }} />
                                    <h2>加载失败</h2>
                                    <p>{error}</p>
                                    <Button type="primary" onClick={() => loadProjects(activeCode || undefined)}>重试</Button>
                                </div>
                            ) : !activeCode ? (
                                <>
                                    <div className="zide-welcome-card">
                                        <div className="zide-logo">ZS</div>
                                        <h2>ZScript 工程工作台</h2>
                                        <p>像在 IDEA 中打开工程一样编写、分析、调试多文件 ZLang 项目。</p>
                                        <div className="zide-welcome-actions">
                                            <Button type="primary" icon={<PlusOutlined />} onClick={openNewProjectModal}>新建工程</Button>
                                            <Button onClick={() => loadProjects()}>刷新工程</Button>
                                        </div>
                                    </div>
                                    <div className="zide-quick-grid">
                                        {Object.entries(TEMPLATES).map(([key, tpl]) => (
                                            <div
                                                key={key}
                                                className="zide-quick-card"
                                                onClick={() => {
                                                    setNewProject({ projectName: '', projectCode: '', description: tpl.desc, template: key })
                                                    setNewProjectOpen(true)
                                                }}
                                            >
                                                <FileTextOutlined />
                                                <div>
                                                    <div>{tpl.label}</div>
                                                    <small>{tpl.desc} · {Object.keys(tpl.files).join(' / ')}</small>
                                                </div>
                                            </div>
                                        ))}
                                    </div>
                                    <div className="zide-shortcuts">
                                        <span><kbd>⌘S</kbd> 保存</span>
                                        <span><kbd>⌘↵</kbd> 运行</span>
                                        <span><kbd>⌘⇧F</kbd> 文件过滤</span>
                                    </div>
                                </>
                            ) : (
                                <div className="zide-welcome-card">
                                    <div className="zide-logo">ZS</div>
                                    <h2>{project?.projectName}</h2>
                                    <p>在左侧工程树中选择一个文件打开，或直接运行当前入口。</p>
                                    <div className="zide-welcome-actions">
                                        <Button type="primary" icon={<CaretRightOutlined />} onClick={handleRun}>运行入口</Button>
                                        <Button icon={<FileAddOutlined />} onClick={() => setNewFileOpen(true)}>新建文件</Button>
                                    </div>
                                    <div className="zide-quick-grid">
                                        {Object.keys(contents).slice(0, 6).map((path) => (
                                            <div key={path} className="zide-quick-card" onClick={() => openFile(path)}>
                                                <FileTextOutlined />
                                                <div>
                                                    <div>{path.split('/').pop()}</div>
                                                    <small>{path}</small>
                                                </div>
                                            </div>
                                        ))}
                                    </div>
                                </div>
                            )}
                        </div>
                    )}

                    {bottomOpen && (
                        <div className="zide-bottom">
                            <div className="zide-bottom-head">
                                <button
                                    type="button"
                                    className={`zide-bottom-tab ${bottomTab === 'run' ? 'active' : ''}`}
                                    onClick={() => setBottomTab('run')}
                                >
                                    <CaretRightOutlined />
                                    <span>运行</span>
                                    {running && <span className="zide-run-pulse" />}
                                </button>
                                <button
                                    type="button"
                                    className={`zide-bottom-tab ${bottomTab === 'problems' ? 'active' : ''}`}
                                    onClick={() => setBottomTab('problems')}
                                >
                                    <BugOutlined />
                                    <span>问题</span>
                                    {diagnostics.length > 0 && <span className="zide-bottom-count">{diagnostics.length}</span>}
                                </button>
                                <span className="zide-bottom-actions">
                                    <button type="button" className="zide-icon-btn" title="最小化" onClick={() => setBottomOpen(false)}>
                                        <MinusOutlined />
                                    </button>
                                    <button type="button" className="zide-icon-btn" title="关闭面板" onClick={() => setBottomOpen(false)}>
                                        <CloseOutlined />
                                    </button>
                                </span>
                            </div>
                            <div className="zide-bottom-body">
                                {bottomTab === 'run' ? (
                                    <>
                                        {!runState && !running && (
                                            <div className="zide-empty-panel">
                                                点击工具栏「运行」或按 ⌘↵ 执行当前入口，输出与返回值会显示在这里。
                                            </div>
                                        )}
                                        {running && (
                                            <div className="zide-empty-panel"><Spin size="small" /> 正在运行 {runEntry || '入口'}…</div>
                                        )}
                                        {runState && (
                                            <>
                                                <div className="zide-run-banner">
                                                    <CaretRightOutlined className="entry" />
                                                    <span className="entry">{runState.entry || runEntry || '(顶层脚本)'}</span>
                                                    {runSuccess ? (
                                                        <span className="status-ok"><CheckCircleFilled /> 运行成功</span>
                                                    ) : (
                                                        <span className="status-fail"><CloseCircleFilled /> {runState.phase === 'compile' ? '编译失败' : runState.phase === 'timeout' ? '运行超时' : '运行失败'}</span>
                                                    )}
                                                    {runState.status && <span>status: {runState.status}</span>}
                                                    <span className="meta">耗时 {runState.durationMs ?? 0} ms</span>
                                                </div>
                                                {hasLogs && runState.logs.map((log, idx) => {
                                                    const level = String(log.level || 'info').toLowerCase()
                                                    const loc = log.script ? `${log.script}${log.line != null && log.line > 0 ? `:${log.line}` : ''}` : ''
                                                    return (
                                                        <div
                                                            key={idx}
                                                            className={`zide-log-line ${log.script ? 'clickable' : ''}`}
                                                            onClick={() => log.script && openLocation(log.script, log.line)}
                                                        >
                                                            <span className={`zide-log-level ${level}`}>{LEVEL_LABEL[level] || level.toUpperCase()}</span>
                                                            {loc && <span className="zide-log-loc">{loc}</span>}
                                                            <span className="zide-log-msg">{log.message != null ? String(log.message) : ''}</span>
                                                        </div>
                                                    )
                                                })}
                                                {runSuccess && (
                                                    <div className="zide-result-block">
                                                        <div className="zide-result-label">返回值{runState.resultType ? ` · ${runState.resultType}` : ''}</div>
                                                        <pre className="zide-result-value">{prettyValue(runState.result)}</pre>
                                                    </div>
                                                )}
                                                {!runSuccess && (
                                                    <div className="zide-error-block">
                                                        <span className="code">{runState.errorCode || 'E_RUNTIME'}</span>
                                                        <span>{runState.errorMessage || '运行失败'}</span>
                                                        {(runState.script || runState.line > 0) && (
                                                            <div className="loc">
                                                                位置：{runState.script || '未知'}{runState.line > 0 ? `:${runState.line}` : ''}
                                                                {runState.function ? ` · 函数 ${runState.function}` : ''}
                                                            </div>
                                                        )}
                                                        {runState.hint && <div className="loc">提示：{runState.hint}</div>}
                                                    </div>
                                                )}
                                            </>
                                        )}
                                    </>
                                ) : (
                                    <>
                                        {diagnostics.length === 0 ? (
                                            <div className="zide-empty-panel">未发现问题。</div>
                                        ) : diagnostics.map((d, idx) => (
                                            <div
                                                key={`${d.code}:${d.script}:${d.line}:${idx}`}
                                                className="zide-problem-row"
                                                onClick={() => d.script && openLocation(d.script, d.line)}
                                            >
                                                <ExclamationCircleFilled />
                                                <div>
                                                    <span className="zide-problem-msg">{d.message || d.code}</span>
                                                    {d.script && (
                                                        <span className="zide-problem-loc">{d.script}{d.line > 0 ? `:${d.line}` : ''}</span>
                                                    )}
                                                    {d.hint && <div className="zide-problem-loc">提示：{d.hint}</div>}
                                                </div>
                                            </div>
                                        ))}
                                    </>
                                )}
                            </div>
                        </div>
                    )}
                </div>
            </div>

            <div className="zide-statusbar">
                <span className="group">
                    <span className={`zide-status-dot ${dirtyPaths.length > 0 ? 'dirty' : ''}`} />
                    <span className="accent">{project?.projectName || '无工程'}</span>
                    {project?.projectCode && <span>{project.projectCode}</span>}
                </span>
                <span className="group">
                    {dirtyPaths.length > 0 ? (
                        <span className="warn">{dirtyPaths.length} 个文件未保存</span>
                    ) : (
                        <span className="ok">已全部保存</span>
                    )}
                </span>
                <span className="group" onClick={() => { setBottomTab('problems'); setBottomOpen(true) }} style={{ cursor: 'pointer' }}>
                    <BugOutlined />
                    <span className={diagnostics.length > 0 ? 'err' : 'ok'}>{diagnostics.length} 个问题</span>
                </span>
                <span className="spacer" />
                {analysis && (
                    <span className={`group ${analysis.success ? 'ok' : 'err'}`}>
                        {analysis.success ? '编译通过' : '编译错误'}
                    </span>
                )}
                {runState && (
                    <span className={`group ${runSuccess ? 'ok' : 'err'}`}>
                        {runSuccess ? '上次运行成功' : '上次运行失败'} · {runState.durationMs ?? 0}ms
                    </span>
                )}
                <span className="group">ZLang</span>
                <span className="group">UTF-8</span>
                <span className="group">空格: 2</span>
                <span className="group">{Object.keys(contents).length} 文件</span>
                <span className="group">{openTabs.length} 标签</span>
            </div>

            <Modal
                open={newProjectOpen}
                title="新建 ZLang 工程"
                okText="创建"
                cancelText="取消"
                confirmLoading={creating}
                onOk={createProject}
                onCancel={() => setNewProjectOpen(false)}
                destroyOnHidden
            >
                <div className="zide-modal-form">
                    <div className="zide-modal-field">
                        <label>工程名称</label>
                        <Input
                            value={newProject.projectName}
                            onChange={(e) => setNewProject((p) => ({ ...p, projectName: e.target.value }))}
                            placeholder="例如：订单清洗脚本"
                            autoFocus
                        />
                    </div>
                    <div className="zide-modal-field">
                        <label>工程编码（留空自动生成）</label>
                        <Input
                            value={newProject.projectCode}
                            onChange={(e) => setNewProject((p) => ({ ...p, projectCode: e.target.value }))}
                            placeholder="字母/数字/-/_，最长 64"
                        />
                    </div>
                    <div className="zide-modal-field">
                        <label>描述</label>
                        <Input
                            value={newProject.description}
                            onChange={(e) => setNewProject((p) => ({ ...p, description: e.target.value }))}
                            placeholder="工程用途说明（可选）"
                        />
                    </div>
                    <div className="zide-modal-field">
                        <label>初始模板</label>
                        <div className="zide-template-grid">
                            {Object.entries(TEMPLATES).map(([key, tpl]) => (
                                <div
                                    key={key}
                                    className={`zide-template-opt ${newProject.template === key ? 'active' : ''}`}
                                    onClick={() => setNewProject((p) => ({ ...p, template: key }))}
                                >
                                    <strong>{tpl.label}</strong>
                                    <span>{tpl.desc}</span>
                                    <span>{Object.keys(tpl.files).join(' · ')}</span>
                                </div>
                            ))}
                        </div>
                    </div>
                </div>
            </Modal>

            <Modal
                open={newFileOpen}
                title="新建脚本文件"
                okText="创建"
                cancelText="取消"
                onOk={createNewFile}
                onCancel={() => { setNewFileOpen(false); setNewFile({ path: '', template: 'function' }) }}
                destroyOnHidden
            >
                <div className="zide-modal-form">
                    <div className="zide-modal-field">
                        <label>文件路径（相对工程根目录，自动补 .zs）</label>
                        <Input
                            value={newFile.path}
                            onChange={(e) => setNewFile((p) => ({ ...p, path: e.target.value }))}
                            onPressEnter={createNewFile}
                            placeholder="例如 lib/util.zs 或 script.zs"
                            autoFocus
                        />
                    </div>
                    <div className="zide-modal-field">
                        <label>文件模板</label>
                        <div className="zide-template-grid">
                            {Object.entries(FILE_TEMPLATES).map(([key, tpl]) => (
                                <div
                                    key={key}
                                    className={`zide-template-opt ${newFile.template === key ? 'active' : ''}`}
                                    onClick={() => setNewFile((p) => ({ ...p, template: key }))}
                                >
                                    <strong>{tpl.label}</strong>
                                    <span>{key === 'function' ? 'export fn helper(x)' : key === 'main' ? 'fn main()' : '空白源码'}</span>
                                </div>
                            ))}
                        </div>
                    </div>
                </div>
            </Modal>

            {authRequired && (
                <div className="zide-auth-overlay">
                    <div className="zide-auth-card">
                        <h3>需要 API Key</h3>
                        <p>工程工作台接口受 z-script API Key 保护。请粘贴控制台签发的 Key，或前往控制台创建。</p>
                        <Input.Password
                            value={apiKeyInput}
                            onChange={(e) => setApiKeyInput(e.target.value)}
                            onPressEnter={saveApiKey}
                            placeholder="粘贴 API Key"
                        />
                        <div className="zide-auth-actions">
                            <Button type="primary" onClick={saveApiKey}>保存并重试</Button>
                            <Button onClick={() => { window.location.href = at('/z-script/console') }}>去控制台签发</Button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    )
}
