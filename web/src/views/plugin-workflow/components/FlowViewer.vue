<script setup lang="ts">
/**
 * 只读流程图(带进度着色)。
 *
 * 复用契约里的坐标与尺寸,不引入任何图编辑库:渲染 = HTML 节点 + 一层 SVG 连线。
 * 实例详情、业务面板、任务抽屉都用它,保证"设计器里长什么样,详情里就长什么样"。
 */
import { computed } from 'vue'
import { nodeMeta, nodeSize, type FlowDocument } from '../flow'
import type { WorkflowNodeState, WorkflowTask } from '@/api'

const props = defineProps<{
  flow: FlowDocument
  nodeStates?: WorkflowNodeState[]
  tasks?: WorkflowTask[]
}>()

interface PositionedNode {
  id: string
  name: string
  type: string
  x: number
  y: number
  width: number
  height: number
  shape: string
  color: string
  icon: string
  state: 'completed' | 'current' | 'pending'
  pendingTask: number
}

const stateMap = computed(() => {
  const map = new Map<string, 'completed' | 'current' | 'pending'>()
  ;(props.nodeStates ?? []).forEach((item) => map.set(item.nodeId, item.status))
  return map
})

const nodes = computed<PositionedNode[]>(() =>
  props.flow.nodes.map((node) => {
    const meta = nodeMeta(node.type)
    const size = nodeSize(node)
    return {
      id: node.id,
      name: node.name || meta.label,
      type: node.type,
      x: node.x,
      y: node.y,
      width: size.w,
      height: size.h,
      shape: meta.shape,
      color: meta.color,
      icon: meta.icon,
      state: stateMap.value.get(node.id) ?? 'pending',
      pendingTask: (props.tasks ?? []).filter((task) => task.nodeId === node.id && task.status === 'PENDING').length,
    }
  }),
)

const bounds = computed(() => {
  const right = nodes.value.reduce((max, node) => Math.max(max, node.x + node.width), 0)
  const bottom = nodes.value.reduce((max, node) => Math.max(max, node.y + node.height), 0)
  return { width: Math.max(right + 120, 520), height: Math.max(bottom + 120, 300) }
})

function anchorRight(node: PositionedNode) {
  return { x: node.x + node.width, y: node.y + node.height / 2 }
}

function anchorLeft(node: PositionedNode) {
  return { x: node.x, y: node.y + node.height / 2 }
}

function pathOf(sourceId: string, targetId: string): string {
  const source = nodes.value.find((node) => node.id === sourceId)
  const target = nodes.value.find((node) => node.id === targetId)
  if (!source || !target) return ''
  const from = anchorRight(source)
  const to = anchorLeft(target)
  const gap = Math.max((to.x - from.x) / 2, 40)
  return `M ${from.x} ${from.y} C ${from.x + gap} ${from.y}, ${to.x - gap} ${to.y}, ${to.x} ${to.y}`
}

const edges = computed(() =>
  props.flow.edges
    .map((edge) => ({ ...edge, path: pathOf(edge.source, edge.target) }))
    .filter((edge) => edge.path),
)
</script>

<template>
  <div class="wf-viewer">
    <div class="wf-viewer__canvas" :style="{ width: `${bounds.width}px`, height: `${bounds.height}px` }">
      <svg class="wf-viewer__edges" :width="bounds.width" :height="bounds.height">
        <defs>
          <marker id="wf-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto">
            <path d="M0,0 L8,4 L0,8 z" fill="var(--shi-text-muted)" />
          </marker>
        </defs>
        <g v-for="edge in edges" :key="edge.id">
          <path
            :d="edge.path"
            class="wf-viewer__edge"
            marker-end="url(#wf-arrow)"
          />
          <text
            v-if="edge.name"
            :x="(nodes.find((n) => n.id === edge.source)?.x ?? 0) + 190"
            :y="(nodes.find((n) => n.id === edge.source)?.y ?? 0) + 20"
            class="wf-viewer__edge-label"
          >
            {{ edge.name }}
          </text>
        </g>
      </svg>

      <div
        v-for="node in nodes"
        :key="node.id"
        class="wf-viewer__node"
        :class="[
          `is-${node.state}`,
          `shape-${node.shape}`,
        ]"
        :style="{
          left: `${node.x}px`,
          top: `${node.y}px`,
          width: `${node.width}px`,
          height: `${node.height}px`,
          '--node-color': node.color,
        }"
      >
        <span class="wf-viewer__icon">{{ node.icon }}</span>
        <span class="wf-viewer__name">{{ node.name }}</span>
        <span v-if="node.state === 'current'" class="wf-viewer__badge">进行中</span>
        <span v-else-if="node.pendingTask" class="wf-viewer__badge is-task">待办 {{ node.pendingTask }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.wf-viewer {
  width: 100%;
  overflow: auto;
  background: var(--shi-surface-2);
  border: 1px solid var(--shi-border);
  border-radius: 8px;
}

.wf-viewer__canvas {
  position: relative;
  background-image: radial-gradient(circle, var(--shi-divider-strong) 1px, transparent 1px);
  background-size: 16px 16px;
}

.wf-viewer__edges {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.wf-viewer__edge {
  fill: none;
  stroke: var(--shi-text-muted);
  stroke-width: 1.5;
  opacity: 0.7;
}

.wf-viewer__edge-label {
  font-size: 11px;
  fill: var(--shi-text-muted);
}

.wf-viewer__node {
  position: absolute;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 0 12px;
  box-sizing: border-box;
  border: 1px solid var(--shi-border);
  background: var(--shi-surface);
  color: var(--shi-text);
  box-shadow: var(--shi-shadow-sm);
  font-size: 13px;
}

.shape-rect {
  border-radius: 8px;
  border-left: 3px solid var(--node-color);
  justify-content: flex-start;
}

.shape-pill {
  border-radius: 22px;
  background: color-mix(in srgb, var(--node-color) 12%, var(--shi-surface));
  border-color: color-mix(in srgb, var(--node-color) 40%, var(--shi-border));
}

.shape-diamond {
  border-radius: 6px;
  transform: rotate(45deg);
  padding: 0;
}

.shape-diamond .wf-viewer__name,
.shape-diamond .wf-viewer__badge {
  display: none;
}

.shape-diamond .wf-viewer__icon {
  transform: rotate(-45deg);
  font-size: 18px;
}

.wf-viewer__icon {
  color: var(--node-color);
  font-weight: 600;
  flex: none;
}

.wf-viewer__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wf-viewer__badge {
  position: absolute;
  top: -9px;
  right: -6px;
  padding: 0 6px;
  border-radius: 9px;
  background: var(--node-color);
  color: #fff;
  font-size: 10px;
  line-height: 16px;
}

.wf-viewer__badge.is-task {
  background: #fa8c16;
}

.is-completed {
  border-color: color-mix(in srgb, #42b883 60%, var(--shi-border));
  background: color-mix(in srgb, #42b883 8%, var(--shi-surface));
  opacity: 0.92;
}

.is-current {
  border-color: var(--node-color);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--node-color) 18%, transparent);
}

.is-pending {
  opacity: 0.6;
}

.wf-viewer__node.shape-diamond.is-completed,
.wf-viewer__node.shape-diamond.is-current {
  background: var(--shi-surface);
}
</style>
