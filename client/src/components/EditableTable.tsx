import React, { useState } from 'react';
import { Table, Input, Button, Space, message } from 'antd';
import { CheckOutlined, CloseOutlined } from '@ant-design/icons';

interface EditableTableProps {
  dataSource: Record<string, any>[];
  columns: any[];
  onSave?: (record: Record<string, any>) => void;
}

const EditableTable: React.FC<EditableTableProps> = ({
  dataSource,
  columns,
  onSave,
}) => {
  const [editingKey, setEditingKey] = useState<string | number>('');
  const [editingData, setEditingData] = useState<Record<string, any>>({});

  const isEditing = (record: any) => record.key === editingKey;

  const edit = (record: any) => {
    setEditingKey(record.key);
    setEditingData({ ...record });
  };

  const cancel = () => {
    setEditingKey('');
    setEditingData({});
  };

  const save = async (key: string | number) => {
    try {
      if (onSave) {
        await onSave(editingData);
      }
      setEditingKey('');
      setEditingData({});
      message.success('保存成功');
    } catch (error: any) {
      message.error('保存失败: ' + error.message);
    }
  };

  const editableColumns = columns.map((col) => {
    if (!col.editable) {
      return col;
    }
    return {
      ...col,
      onCell: (record: any) => ({
        record,
        inputType: col.inputType || 'text',
        dataIndex: col.dataIndex,
        title: col.title,
        editing: isEditing(record),
      }),
    };
  });

  editableColumns.push({
    title: '操作',
    dataIndex: 'operation',
    render: (_: any, record: any) => {
      const editable = isEditing(record);
      return editable ? (
        <Space>
          <Button
            type="link"
            icon={<CheckOutlined />}
            onClick={() => save(record.key)}
          >
            保存
          </Button>
          <Button type="link" icon={<CloseOutlined />} onClick={cancel}>
            取消
          </Button>
        </Space>
      ) : (
        <Button type="link" onClick={() => edit(record)}>
          编辑
        </Button>
      );
    },
  });

  return <Table columns={editableColumns} dataSource={dataSource} />;
};

export default EditableTable;

