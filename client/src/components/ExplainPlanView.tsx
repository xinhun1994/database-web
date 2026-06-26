// @AI-Begin Ep1Ev 20260625 Claude
import React from 'react';
import { Tree, Tag, Empty, Typography } from 'antd';
import type { DataNode } from 'antd/es/tree';

const { Text } = Typography;

export interface ExplainNode {
  operation?: string;
  objectName?: string;
  accessType?: string;
  estimatedRows?: number;
  cost?: number;
  costPercent?: number;
  extra?: string;
  children?: ExplainNode[];
}

export interface ExplainTree {
  databaseType?: string;
  totalCost?: number;
  root?: ExplainNode;
  raw?: string;
}

/**
 * 执行计划树视图：树形 + 代价占比 + 访问方式标签。
 */
const ExplainPlanView: React.FC<{ tree?: ExplainTree }> = ({ tree }) => {
  if (!tree || !tree.root) {
    return <Empty description="暂无执行计划" />;
  }

  const toDataNode = (node: ExplainNode, key: string): DataNode => {
    const pct = node.costPercent;
    const color = pct == null ? 'default' : pct >= 50 ? 'red' : pct >= 20 ? 'orange' : 'green';
    return {
      key,
      title: (
        <span>
          <Text strong>{node.operation || '节点'}</Text>
          {node.objectName ? <Text type="secondary"> · {node.objectName}</Text> : null}
          {node.accessType ? <Tag style={{ marginLeft: 8 }}>{node.accessType}</Tag> : null}
          {node.estimatedRows != null ? <Tag color="blue">行≈{node.estimatedRows}</Tag> : null}
          {node.cost != null ? <Tag>cost {node.cost}</Tag> : null}
          {pct != null ? <Tag color={color}>{pct}%</Tag> : null}
          {node.extra ? <Text type="secondary" style={{ marginLeft: 8 }}>{node.extra}</Text> : null}
        </span>
      ),
      children: (node.children || []).map((c, i) => toDataNode(c, `${key}-${i}`)),
    };
  };

  return (
    <div>
      <div style={{ marginBottom: 8 }}>
        <Tag color="geekblue">{tree.databaseType}</Tag>
        {tree.totalCost != null ? <Tag>总代价 {tree.totalCost}</Tag> : null}
      </div>
      <Tree defaultExpandAll showLine treeData={[toDataNode(tree.root, '0')]} selectable={false} />
    </div>
  );
};

export default ExplainPlanView;
// @AI-End Ep1Ev 20260625 Claude
