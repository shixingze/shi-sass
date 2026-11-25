/**
 * 工作流插件(shi-plugin-workflow)的接口类型。
 *
 * 与契约对应的部分是 `flowJson`(字符串):设计器产出、引擎消费,后端不替它做结构转换,
 * 这样别的项目也能拿同一份 JSON 直接喂给自己的引擎。
 */

export interface FlowIssue {
  nodeId: string | null
  edgeId: string | null
  field: string | null
  message: string
}

export interface WorkflowDefinition {
  id: string
  key: string
  name: string
  category: string | null
  status: number
  latestVersion: number
  publishedVersion: number | null
  remark: string | null
  updatedAt: string
}

export interface WorkflowDefinitionDetail {
  definition: WorkflowDefinition
  flowJson: string | null
  publishedJson: string | null
  issues: FlowIssue[]
}

export interface WorkflowDefinitionCreateReq {
  key: string
  name: string
  category?: string
  remark?: string
  flowJson?: string
}

export interface WorkflowDefinitionSaveReq {
  name?: string
  category?: string
  remark?: string
  flowJson?: string
}

export interface WorkflowDefinitionQuery {
  keyword?: string
  status?: number
  page?: number
  size?: number
}

export type WorkflowInstanceStatus = 'RUNNING' | 'COMPLETED' | 'REJECTED' | 'WITHDRAWN' | 'TERMINATED'

export interface WorkflowInstance {
  id: string
  defKey: string
  defName: string
  defVersion: number
  businessKey: string | null
  bizType: string | null
  bizId: string | null
  status: WorkflowInstanceStatus
  starterName: string | null
  startedAt: string
  endedAt: string | null
  currentNodes: string | null
}

export interface WorkflowNodeState {
  nodeId: string
  status: 'completed' | 'current' | 'pending'
}

export interface WorkflowTask {
  id: string
  instanceId: string
  nodeId: string
  nodeName: string
  taskName: string
  assigneeId: string | null
  assigneeName: string | null
  assigneeExpr: string | null
  formKey: string | null
  status: 'PENDING' | 'COMPLETED' | 'REJECTED' | 'CANCELLED'
  outcome: 'APPROVE' | 'REJECT' | null
  commentText: string | null
  dueAt: string | null
  createdAt: string
  completedAt: string | null
  completedName: string | null
  defName: string | null
  businessKey: string | null
  bizType: string | null
  bizId: string | null
  instanceStatus: WorkflowInstanceStatus | null
}

export interface WorkflowOperation {
  action: string
  nodeName: string | null
  operatorName: string | null
  commentText: string | null
  createdAt: string
}

export interface WorkflowInstanceDetail {
  instance: WorkflowInstance
  flowJson: string
  nodeStates: WorkflowNodeState[]
  tasks: WorkflowTask[]
  operations: WorkflowOperation[]
  variables: Record<string, unknown>
}

export interface WorkflowInstanceQuery {
  keyword?: string
  status?: string
  defKey?: string
  page?: number
  size?: number
}

export interface WorkflowStartReq {
  defKey: string
  bizType?: string
  bizId?: string
  businessKey?: string
  variables?: Record<string, unknown>
}

export interface WorkflowWithdrawReq {
  reason?: string
}

export interface WorkflowCompleteReq {
  outcome?: 'APPROVE' | 'REJECT'
  comment?: string
  variables?: Record<string, unknown>
}

export interface WorkflowTaskQuery {
  scope?: 'todo' | 'done'
  keyword?: string
  page?: number
  size?: number
}

/** 请假单(演示业务):业务表自己的字段,流程信息在绑定的 instanceId 上。 */
export interface WorkflowLeave {
  id: string
  title: string
  days: number
  reason: string | null
  status: number
  applicantName: string | null
  createdAt: string
  instanceId: string | null
  instanceStatus: WorkflowInstanceStatus | null
}

export interface WorkflowLeaveCreateReq {
  title: string
  days: number
  reason?: string
}

export interface WorkflowLeaveQuery {
  keyword?: string
  status?: number
  page?: number
  size?: number
}
