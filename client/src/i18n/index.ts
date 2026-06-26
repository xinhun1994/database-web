// @AI-Begin I18n1 20260625 Claude
import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';

/**
 * 国际化框架（react-i18next）。先搭框架并预留 zh/en 资源，文案逐步抽取。
 */
const resources = {
  zh: {
    translation: {
      'menu.connection': '连接管理',
      'menu.explorer': '数据库对象',
      'menu.query': 'SQL查询',
      'menu.dashboard': '数据看板',
      'menu.performance': '性能分析',
      'menu.sqlSnippets': '我的 SQL',
      'menu.copilot': 'AI Copilot',
      'common.confirm': '确认',
      'common.cancel': '取消',
      'tx.autoCommit': '自动提交',
      'tx.manualCommit': '手动提交',
      'tx.uncommitted': '有未提交事务',
      'tx.clean': '无未提交更改',
      'theme.toDark': '切换到暗色',
      'theme.toLight': '切换到亮色',
      'lang.switch': '语言 / Language',
    },
  },
  en: {
    translation: {
      'menu.connection': 'Connections',
      'menu.explorer': 'Database Objects',
      'menu.query': 'SQL Query',
      'menu.dashboard': 'Dashboards',
      'menu.performance': 'Performance',
      'menu.sqlSnippets': 'My SQL',
      'menu.copilot': 'AI Copilot',
      'common.confirm': 'Confirm',
      'common.cancel': 'Cancel',
      'tx.autoCommit': 'Auto-commit',
      'tx.manualCommit': 'Manual commit',
      'tx.uncommitted': 'Uncommitted transaction',
      'tx.clean': 'No pending changes',
      'theme.toDark': 'Switch to dark',
      'theme.toLight': 'Switch to light',
      'lang.switch': '语言 / Language',
    },
  },
};

const saved = typeof localStorage !== 'undefined' ? localStorage.getItem('app-lang') : null;

i18n.use(initReactI18next).init({
  resources,
  lng: saved || 'zh',
  fallbackLng: 'zh',
  interpolation: { escapeValue: false },
});

export default i18n;
// @AI-End I18n1 20260625 Claude
