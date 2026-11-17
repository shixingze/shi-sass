/** 示例插件(shi-plugin-demo)的接口类型。id 是字符串(后端 Long)。 */

export interface GadgetResp {
  id: string
  name: string
  spec: string | null
  status: number
  remark: string | null
  createdAt: string
  updatedAt: string
}

export interface GadgetQuery {
  keyword?: string
  page?: number
  size?: number
}

export interface GadgetCreateReq {
  name: string
  spec?: string
  remark?: string
}

export interface GadgetUpdateReq {
  name?: string
  spec?: string
  status?: number
  remark?: string
}
