/**
 * 流程契约的前端镜像。
 *
 * 与后端 `com.shi.plugin.workflow.contract` 一一对应:同一份 JSON,同一套校验规则。
 * 设计器与只读流程图(FlowViewer)都从这里取类型、尺寸和常量,避免"画布一份、详情页另一份"。
 */

export type FlowNodeType =
  | 'start'
  | 'end'
  | 'userTask'
  | 'serviceTask'
  | 'exclusiveGateway'
  | 'parallelGateway'

export interface FlowNodeModel {
  id: string
  type: string
  name: string
  x: number
  y: number
  props: Record<string, unknown>
  extensions?: Record<string, unknown>
}

export interface FlowEdgeModel {
  id: string
  source: string
  target: string
  name: string
  props: Record<string, unknown>
  extensions?: Record<string, unknown>
}

export interface FlowVariableModel {
  key: string
  name: string
  type: string
  required: boolean
  remark?: string
}

export interface FlowDocument {
  schemaVersion: string
  key?: string
  name?: string
  description?: string
  nodes: FlowNodeModel[]
  edges: FlowEdgeModel[]
  variables: FlowVariableModel[]
  extensions: Record<string, unknown>
}

interface NodeMeta {
  label: string
  shape: 'circle' | 'pill' | 'rect' | 'diamond'
  width: number
  height: number
  color: string
  icon: string
}

export const NODE_META: Record<FlowNodeType, NodeMeta> = {
  start: { label: '开始', shape: 'pill', width: 96, height: 44, color: '#42b883', icon: '▶' },
  end: { label: '结束', shape: 'pill', width: 96, height: 44, color: '#8a94a6', icon: '■' },
  userTask: { label: '人工审批', shape: 'rect', width: 176, height: 64, color: '#1677ff', icon: '人' },
  serviceTask: { label: '自动任务', shape: 'rect', width: 176, height: 64, color: '#722ed1', icon: '⚙' },
  exclusiveGateway: { label: '排他网关', shape: 'diamond', width: 64, height: 64, color: '#fa8c16', icon: '×' },
  parallelGateway: { label: '并行网关', shape: 'diamond', width: 64, height: 64, color: '#13c2c2', icon: '+' },
}

export const PALETTE: Array<{ type: FlowNodeType; label: string; hint: string }> = [
  { type: 'start', label: '开始', hint: '流程唯一入口' },
  { type: 'userTask', label: '人工审批', hint: '生成待办,等人办理' },
  { type: 'serviceTask', label: '自动任务', hint: '调用 bean#method' },
  { type: 'exclusiveGateway', label: '排他网关', hint: '按条件选一条分支' },
  { type: 'parallelGateway', label: '并行网关', hint: '分叉 / 汇聚' },
  { type: 'end', label: '结束', hint: '流程终点' },
]

export const INSTANCE_STATUS_LABELS: Record<string, string> = {
  RUNNING: '审批中',
  COMPLETED: '已通过',
  REJECTED: '已驳回',
  WITHDRAWN: '已撤回',
  TERMINATED: '已终止',
}

export const INSTANCE_STATUS_COLORS: Record<string, string> = {
  RUNNING: 'processing',
  COMPLETED: 'success',
  REJECTED: 'error',
  WITHDRAWN: 'default',
  TERMINATED: 'default',
}

export const TASK_STATUS_LABELS: Record<string, string> = {
  PENDING: '待办',
  COMPLETED: '已通过',
  REJECTED: '已驳回',
  CANCELLED: '已取消',
}

export const ACTION_LABELS: Record<string, string> = {
  START: '发起',
  ENTER: '进入节点',
  APPROVE: '通过',
  REJECT: '驳回',
  WITHDRAW: '撤回',
  COMPLETE: '流程结束',
  CANCEL: '取消',
}

export function nodeMeta(type: string): NodeMeta {
  return NODE_META[(type as FlowNodeType)] ?? {
    label: type,
    shape: 'rect',
    width: 176,
    height: 64,
    color: '#8a94a6',
    icon: '?',
  }
}

/** 节点的几何尺寸(画布、连线锚点、只读视图共用)。 */
export function nodeSize(node: FlowNodeModel): { w: number; h: number } {
  const meta = nodeMeta(node.type)
  return { w: meta.width, h: meta.height }
}

/** 空白流程:只有开始 → 结束,保证"新建即可发布"。 */
export function emptyFlow(key = '', name = ''): FlowDocument {
  return {
    schemaVersion: '1.0',
    key,
    name,
    description: '',
    nodes: [
      { id: 'start', type: 'start', name: '开始', x: 120, y: 180, props: {} },
      { id: 'end', type: 'end', name: '结束', x: 640, y: 180, props: {} },
    ],
    edges: [{ id: 'e1', source: 'start', target: 'end', name: '', props: {} }],
    variables: [],
    extensions: {},
  }
}

/** 与后端 DefaultFlows.LEAVE_APPROVAL 等价的模板(用于"从示例创建")。 */
export function leaveTemplate(): FlowDocument {
  return {
    schemaVersion: '1.0',
    key: 'leave_approval',
    name: '请假审批',
    description: '部门主管审批;超过 3 天再走人事备案',
    nodes: [
      { id: 'start', type: 'start', name: '发起', x: 80, y: 170, props: {} },
      {
        id: 'manager',
        type: 'userTask',
        name: '部门主管审批',
        x: 230,
        y: 170,
        props: { assignee: 'role:manager', formKey: 'leave_form', dueInHours: 24, bizActions: { onEnter: 'leaveBizHandler#handle' } },
      },
      { id: 'gw_days', type: 'exclusiveGateway', name: '天数判断', x: 450, y: 170, props: {} },
      { id: 'hr', type: 'userTask', name: '人事备案', x: 600, y: 80, props: { assignee: 'role:hr', dueInHours: 48 } },
      { id: 'end', type: 'end', name: '结束', x: 790, y: 170, props: {} },
    ],
    edges: [
      { id: 'e1', source: 'start', target: 'manager', name: '', props: {} },
      { id: 'e2', source: 'manager', target: 'gw_days', name: '同意', props: {} },
      { id: 'e3', source: 'gw_days', target: 'hr', name: '超过 3 天', props: { condition: 'vars.days > 3' } },
      { id: 'e4', source: 'gw_days', target: 'end', name: '3 天以内', props: { isDefault: true } },
      { id: 'e5', source: 'hr', target: 'end', name: '', props: {} },
    ],
    variables: [
      { key: 'title', name: '事由', type: 'string', required: true },
      { key: 'days', name: '请假天数', type: 'number', required: true },
    ],
    extensions: { template: 'leave_approval' },
  }
}

/** 生成一个不易重复的节点 id(不用数组下标,删除节点后不会撞车)。 */
export function newNodeId(nodes: FlowNodeModel[]): string {
  let index = nodes.length + 1
  let id = `n${index}`
  while (nodes.some((node) => node.id === id)) {
    index += 1
    id = `n${index}`
  }
  return id
}

export function newNodeIdForEdge(edges: FlowEdgeModel[]): string {
  let index = edges.length + 1
  let id = `e${index}`
  while (edges.some((edge) => edge.id === id)) {
    index += 1
    id = `e${index}`
  }
  return id
}

/** 解析后端返回的 flowJson;空值给空白流程。 */
export function parseFlow(json: string | null | undefined, key = '', name = ''): FlowDocument {
  if (!json || !json.trim()) {
    return emptyFlow(key, name)
  }
  const parsed = JSON.parse(json) as Partial<FlowDocument>
  return {
    schemaVersion: parsed.schemaVersion ?? '1.0',
    key: parsed.key ?? key,
    name: parsed.name ?? name,
    description: parsed.description ?? '',
    nodes: (parsed.nodes ?? []).map((node) => ({
      id: node.id,
      type: node.type,
      name: node.name ?? '',
      x: Number(node.x ?? 0),
      y: Number(node.y ?? 0),
      props: node.props ?? {},
      extensions: node.extensions ?? {},
    })),
    edges: (parsed.edges ?? []).map((edge) => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      name: edge.name ?? '',
      props: edge.props ?? {},
      extensions: edge.extensions ?? {},
    })),
    variables: (parsed.variables ?? []).map((item) => ({
      key: item.key,
      name: item.name ?? '',
      type: item.type ?? 'string',
      required: Boolean(item.required),
      remark: item.remark,
    })),
    extensions: parsed.extensions ?? {},
  }
}

/**
 * 与后端 FlowValidator 等价的本地校验。
 *
 * 前端先跑一遍是为了"边画边提示";后端仍然会再校验一次,不能只信任客户端。
 */
export function validateFlow(doc: FlowDocument): string[] {
  const issues: string[] = []
  const nodeIds = new Set<string>()
  doc.nodes.forEach((node) => {
    if (!node.id) issues.push('存在没有 id 的节点')
    if (nodeIds.has(node.id)) issues.push(`节点 id 重复:${node.id}`)
    nodeIds.add(node.id)
    if (!node.name.trim()) issues.push(`节点 ${node.id} 缺少名称`)
  })

  const starts = doc.nodes.filter((node) => node.type === 'start')
  if (starts.length !== 1) issues.push(`流程必须有且只有一个开始节点(当前 ${starts.length} 个)`)
  if (doc.nodes.length > 0 && !doc.nodes.some((node) => node.type === 'end')) issues.push('流程至少需要一个结束节点')

  const edgeIds = new Set<string>()
  doc.edges.forEach((edge) => {
    if (edgeIds.has(edge.id)) issues.push(`连线 id 重复:${edge.id}`)
    edgeIds.add(edge.id)
    if (!nodeIds.has(edge.source)) issues.push(`连线 ${edge.id} 的起点不存在`)
    if (!nodeIds.has(edge.target)) issues.push(`连线 ${edge.id} 的终点不存在`)
    if (edge.source === edge.target) issues.push(`连线 ${edge.id} 连接了节点自己`)
  })

  doc.nodes.forEach((node) => {
    const outgoing = doc.edges.filter((edge) => edge.source === node.id)
    const incoming = doc.edges.filter((edge) => edge.target === node.id)
    const label = node.name || node.id
    if (node.type === 'start') {
      if (outgoing.length !== 1) issues.push(`「${label}」开始节点必须只有一条出边`)
      if (incoming.length > 0) issues.push(`「${label}」开始节点不能有入边`)
      return
    }
    if (node.type === 'end') {
      if (outgoing.length > 0) issues.push(`「${label}」结束节点不能有出边`)
      return
    }
    if (outgoing.length === 0) issues.push(`「${label}」必须至少有一条出边`)
    if (node.type === 'userTask') {
      const assignee = String(node.props.assignee ?? '')
      if (!assignee) issues.push(`「${label}」必须设置办理人`)
      else if (!isValidAssignee(assignee)) issues.push(`「${label}」办理人格式不正确:${assignee}`)
    }
    if (node.type === 'serviceTask' && !String(node.props.action ?? '').trim()) {
      issues.push(`「${label}」必须配置 action(bean#method)`)
    }
    if (node.type === 'exclusiveGateway') {
      if (outgoing.length < 2) issues.push(`「${label}」排他网关至少要有两条出边`)
      const defaults = outgoing.filter((edge) => Boolean(edge.props.isDefault))
      if (defaults.length > 1) issues.push(`「${label}」最多只能有一条默认分支`)
      outgoing.forEach((edge) => {
        const condition = String(edge.props.condition ?? '').trim()
        if (edge.props.isDefault && condition) issues.push(`「${label}」的默认分支不需要条件`)
        if (!edge.props.isDefault && !condition) issues.push(`「${label}」的分支缺少条件`)
      })
    }
    if (node.type === 'parallelGateway' && outgoing.length < 2 && incoming.length < 2) {
      issues.push(`「${label}」并行网关至少要分叉或汇聚两条分支`)
    }
  })

  if (starts.length === 1) {
    const reachable = new Set<string>()
    const queue = [starts[0].id]
    while (queue.length > 0) {
      const id = queue.shift() as string
      if (reachable.has(id)) continue
      reachable.add(id)
      doc.edges.filter((edge) => edge.source === id).forEach((edge) => queue.push(edge.target))
    }
    doc.nodes.forEach((node) => {
      if (!reachable.has(node.id)) issues.push(`「${node.name || node.id}」从开始节点走不到`)
    })
  }
  return issues
}

export function isValidAssignee(value: string): boolean {
  return (
    value === 'starter' ||
    value === 'all' ||
    value.startsWith('user:') ||
    value.startsWith('role:') ||
    value.startsWith('dept:') ||
    value.startsWith('expression:')
  )
}
