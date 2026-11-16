/**
 * 文件元数据。内容不在接口里返回,下载走 `/api/v1/system/files/{id}/content`。
 * sizeBytes 是字节数:后端 long 序列化为字符串,前端解析后再格式化。
 */
export interface FileResp {
  id: string
  name: string
  extension: string
  contentType: string
  sizeBytes: string
  sha256: string
  storageType: string
  bizType: string | null
  bizId: string | null
  remark: string | null
  createdAt: string
}

export interface FileQuery {
  keyword?: string
  bizType?: string
  bizId?: string
  page?: number
  size?: number
}

/** 只能改展示名与备注;扩展名由内容决定,不允许修改。 */
export interface FileUpdateReq {
  name: string
  remark?: string
}
