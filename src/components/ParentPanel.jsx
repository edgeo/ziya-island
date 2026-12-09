import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Check, CircleAlert, LoaderCircle, Pencil, Plus, Sparkles, Trash2, X } from 'lucide-react';
import { CATEGORIES, prepareCandidates } from '../lib/dictionary.js';
import { generateEntries } from '../lib/model.js';
import './parent-panel.css';

const DEFAULT_ENDPOINT = 'https://api.openai.com/v1';
const DEFAULT_MODEL = 'gpt-4o-mini';
const EMPTY_DRAFT = { char: '', pinyin: '', words: '', meaning: '', category: 'custom' };
const TABS = ['ai', 'manual'];

function toEntry(draft) {
  return {
    char: draft.char.trim(),
    pinyin: draft.pinyin.trim(),
    words: draft.words.split(/[,，、\n]+/).map((word) => word.trim()).filter(Boolean),
    meaning: draft.meaning.trim(),
    category: draft.category.trim(),
  };
}

function EntryFields({ draft, onChange }) {
  return (
    <div className="parent-entry-fields">
      <label className="parent-field">
        <span>汉字</span>
        <input className="parent-input" value={draft.char} onChange={(event) => onChange('char', event.target.value)} placeholder="猫" required />
      </label>
      <label className="parent-field">
        <span>带调拼音</span>
        <input className="parent-input" value={draft.pinyin} onChange={(event) => onChange('pinyin', event.target.value)} placeholder="māo" autoCapitalize="none" spellCheck={false} required />
      </label>
      <label className="parent-field parent-field-wide">
        <span>常用词</span>
        <input className="parent-input" value={draft.words} onChange={(event) => onChange('words', event.target.value)} placeholder="小猫，花猫" required />
        <small>多个词语用中文或英文逗号分开。</small>
      </label>
      <label className="parent-field parent-field-wide">
        <span>适龄释义</span>
        <textarea className="parent-input parent-textarea" value={draft.meaning} onChange={(event) => onChange('meaning', event.target.value)} placeholder="一种会喵喵叫、喜欢轻轻走路的小动物。" rows={3} required />
      </label>
      <label className="parent-field parent-field-wide">
        <span>分类</span>
        <select className="parent-input" value={draft.category} onChange={(event) => onChange('category', event.target.value)}>
          {CATEGORIES.map(category => <option key={category.id} value={category.id}>{category.label}</option>)}
        </select>
      </label>
    </div>
  );
}

function generationFailure(error) {
  const message = error instanceof Error ? error.message : '';
  if (/401|403|unauthorized|forbidden|api.?key|密钥|鉴权|认证/i.test(message)) {
    return '智能扩字失败：服务验证未通过，请检查 API 密钥与访问权限。';
  }
  if (/429|quota|rate.?limit|配额|限流|额度/i.test(message)) {
    return '智能扩字失败：请求过于频繁或服务额度不足，请稍后重试或检查额度。';
  }
  if (/fetch|network|cors|网络|跨域|连接/i.test(message)) {
    return '智能扩字失败：无法连接模型服务，请检查服务地址、网络和跨域设置。';
  }
  if (/json|parse|解析|格式/i.test(message)) {
    return '智能扩字失败：服务返回的内容无法解析为词条，请重试或手工添加。';
  }
  return '智能扩字失败：请检查服务地址、模型名称和 API 密钥后重试，也可手工添加。';
}

export default function ParentPanel({ dictionary, pending, onPendingChange, onApprove, settings, onSettingsChange, onClose }) {
  const panelId = useId();
  const dialogRef = useRef(null);
  const editorInputRef = useRef(null);
  const requestRef = useRef(null);
  const currentRef = useRef(null);
  currentRef.current = { dictionary, pending, onPendingChange, onClose };

  const [activeTab, setActiveTab] = useState('ai');
  const [apiKey, setApiKey] = useState('');
  const [topic, setTopic] = useState('');
  const [loading, setLoading] = useState(false);
  const [manualDraft, setManualDraft] = useState(EMPTY_DRAFT);
  const [editing, setEditing] = useState(null);
  const [selectedIds, setSelectedIds] = useState([]);
  const [notice, setNotice] = useState({ role: 'status', text: '' });

  const endpoint = settings.endpoint || DEFAULT_ENDPOINT;
  const model = settings.model || DEFAULT_MODEL;
  const editingId = editing?.id;
  const validCandidates = pending.filter((candidate) => candidate.status === 'pending');
  const approvedIds = selectedIds.filter((id) => validCandidates.some((candidate) => candidate.id === id) && editing?.id !== id);

  const closePanel = useCallback(() => {
    const controller = requestRef.current;
    requestRef.current = null;
    controller?.abort();
    setApiKey('');
    currentRef.current.onClose();
  }, []);

  useEffect(() => {
    const dialog = dialogRef.current;
    const previousFocus = document.activeElement;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    dialog.focus({ preventScroll: true });

    function trapKeyboard(event) {
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        closePanel();
        return;
      }
      if (event.key !== 'Tab') return;

      const focusable = [...dialog.querySelectorAll('button:not([disabled]), input:not([disabled]), textarea:not([disabled]), select:not([disabled]), [tabindex="0"]')]
        .filter((element) => element.getClientRects().length > 0);
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (!first) {
        event.preventDefault();
        dialog.focus();
      } else if (!dialog.contains(document.activeElement) || document.activeElement === dialog) {
        event.preventDefault();
        (event.shiftKey ? last : first).focus();
      } else if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }

    function keepFocusInside(event) {
      if (!dialog.contains(event.target)) dialog.focus({ preventScroll: true });
    }

    document.addEventListener('keydown', trapKeyboard, true);
    document.addEventListener('focusin', keepFocusInside);
    return () => {
      document.removeEventListener('keydown', trapKeyboard, true);
      document.removeEventListener('focusin', keepFocusInside);
      document.body.style.overflow = previousOverflow;
      const controller = requestRef.current;
      requestRef.current = null;
      controller?.abort();
      if (previousFocus instanceof HTMLElement && previousFocus.isConnected) previousFocus.focus();
    };
  }, [closePanel]);

  useEffect(() => {
    if (editingId !== undefined) editorInputRef.current?.querySelector('input').focus();
  }, [editingId]);

  function switchTab(event, tab) {
    if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
    event.preventDefault();
    const nextTab = event.key === 'Home' ? 'ai' : event.key === 'End' ? 'manual' : TABS[1 - TABS.indexOf(tab)];
    setActiveTab(nextTab);
    document.getElementById(`${panelId}-tab-${nextTab}`).focus();
  }

  function appendCandidates(rawEntries) {
    const current = currentRef.current;
    const additions = prepareCandidates(rawEntries, current.dictionary, current.pending);
    current.onPendingChange([...current.pending, ...additions]);
    return additions;
  }

  async function handleGenerate(event) {
    event.preventDefault();
    if (requestRef.current) return;
    const controller = new AbortController();
    requestRef.current = controller;
    setLoading(true);
    setNotice({ role: 'status', text: '正在生成 6 个候选字，请稍候。生成后仍需家长逐条审核。' });

    try {
      const rawEntries = await generateEntries({
        endpoint: endpoint.trim(),
        apiKey: apiKey.trim(),
        model: model.trim(),
        topic: topic.trim(),
        count: 6,
        existing: currentRef.current.dictionary,
      }, { signal: controller.signal });
      if (controller.signal.aborted || requestRef.current !== controller) return;
      const additions = appendCandidates(rawEntries);
      const passed = additions.filter((candidate) => candidate.status === 'pending').length;
      setNotice({ role: 'status', text: `已生成 ${additions.length} 个候选字，${passed} 个通过自动校验。请核对内容后勾选加入。` });
    } catch (error) {
      if (controller.signal.aborted || requestRef.current !== controller) return;
      setNotice({ role: 'alert', text: `${generationFailure(error)} 现有待审内容和正式字库均已保留。` });
    } finally {
      if (requestRef.current === controller) {
        requestRef.current = null;
        setLoading(false);
      }
    }
  }

  function cancelGeneration() {
    const controller = requestRef.current;
    requestRef.current = null;
    controller?.abort();
    setLoading(false);
    setNotice({ role: 'status', text: '已取消生成，现有待审内容已保留。' });
  }

  function handleManualAdd(event) {
    event.preventDefault();
    const [candidate] = appendCandidates([toEntry(manualDraft)]);
    setManualDraft(EMPTY_DRAFT);
    setNotice({
      role: candidate.status === 'pending' ? 'status' : 'alert',
      text: candidate.status === 'pending'
        ? '已加入待审区。请核对读音、词义与适龄性，再勾选加入字库。'
        : '候选已保留在待审区，但未通过自动校验。请根据提示编辑修正。',
    });
  }

  function startEditing(candidate) {
    setSelectedIds((ids) => ids.filter((id) => id !== candidate.id));
    setEditing({ id: candidate.id, draft: { ...candidate.entry, words: candidate.entry.words.join('，') } });
  }

  function saveEditing(event) {
    event.preventDefault();
    const others = pending.filter((candidate) => candidate.id !== editing.id);
    const [updated] = prepareCandidates([toEntry(editing.draft)], dictionary, others);
    onPendingChange(pending.map((candidate) => candidate.id === editing.id ? { ...updated, id: candidate.id } : candidate));
    setEditing(null);
    setNotice({
      role: updated.status === 'pending' ? 'status' : 'alert',
      text: updated.status === 'pending'
        ? '修改已保存并通过自动校验，请重新核对并勾选该词条。'
        : '修改已保存，仍有校验问题，请查看该词条的提示。',
    });
  }

  function removeCandidate(candidate) {
    onPendingChange(pending.filter((item) => item.id !== candidate.id));
    setSelectedIds((ids) => ids.filter((id) => id !== candidate.id));
    if (editing?.id === candidate.id) setEditing(null);
    setNotice({ role: 'status', text: `已从待审区移除“${candidate.entry.char || '未填写汉字'}”。` });
  }

  function clearPending() {
    onPendingChange([]);
    setSelectedIds([]);
    setEditing(null);
    setNotice({ role: 'status', text: '已清空待审区，正式字库已保留。' });
  }

  function approveSelection() {
    const added = onApprove(approvedIds);
    setSelectedIds([]);
    setNotice({
      role: 'status',
      text: added > 0 ? `已将 ${added} 个汉字加入正式字库，可以开始认字啦。` : '本次没有新增词条，内容可能已存在，请检查待审区。',
    });
  }

  return (
    <div className="parent-overlay">
      <section className="parent-dialog" ref={dialogRef} role="dialog" aria-modal="true" aria-labelledby={`${panelId}-title`} aria-describedby={`${panelId}-description`} tabIndex={-1}>
        <header className="parent-header">
          <div className="parent-heading">
            <p className="parent-eyebrow">家长陪伴 · 放心识字</p>
            <h2 className="parent-title" id={`${panelId}-title`}>家长字库审核</h2>
            <p className="parent-subtitle" id={`${panelId}-description`}>检查读音、组词与笔顺数据后，仍需家长核对词义与适龄性</p>
          </div>
          <button type="button" className="parent-icon-button" onClick={closePanel} aria-label="关闭家长字库审核">
            <X className="parent-icon" aria-hidden="true" />
          </button>
        </header>

        <div className="parent-body">
          <section className="parent-composer" aria-label="添加候选词条">
            <div className="parent-tabs" role="tablist" aria-label="选择添加方式">
              {TABS.map((tab) => (
                <button type="button" className={`parent-tab${activeTab === tab ? ' parent-tab-active' : ''}`} key={tab} role="tab" id={`${panelId}-tab-${tab}`} aria-controls={`${panelId}-panel-${tab}`} aria-selected={activeTab === tab} tabIndex={activeTab === tab ? 0 : -1} onClick={() => setActiveTab(tab)} onKeyDown={(event) => switchTab(event, tab)}>
                  {tab === 'ai' ? <Sparkles className="parent-icon" aria-hidden="true" /> : <Pencil className="parent-icon" aria-hidden="true" />}
                  {tab === 'ai' ? '智能扩字' : '手工添加'}
                </button>
              ))}
            </div>
            <p className="parent-offline-note">不配置模型也可以使用内置字库，或切换到手工添加。</p>

            <div role="tabpanel" id={`${panelId}-panel-ai`} aria-labelledby={`${panelId}-tab-ai`} hidden={activeTab !== 'ai'}>
              <form className="parent-form" onSubmit={handleGenerate}>
                <label className="parent-field">
                  <span>服务地址</span>
                  <input className="parent-input" type="url" value={endpoint} onChange={(event) => onSettingsChange({ endpoint: event.target.value, model })} placeholder={DEFAULT_ENDPOINT} autoComplete="off" spellCheck={false} required />
                  <small>填写兼容 OpenAI 的基础地址，通常以 /v1 结尾。</small>
                </label>
                <label className="parent-field">
                  <span>API 密钥</span>
                  <input className="parent-input" type="password" value={apiKey} onChange={(event) => setApiKey(event.target.value)} placeholder="仅用于本次弹窗" autoComplete="off" autoCapitalize="none" spellCheck={false} aria-describedby={`${panelId}-key-hint`} required />
                  <small id={`${panelId}-key-hint`}>只保存在当前弹窗内存中，关闭即清除，不写入设置或日志。</small>
                </label>
                <label className="parent-field">
                  <span>模型名称</span>
                  <input className="parent-input" value={model} onChange={(event) => onSettingsChange({ endpoint, model: event.target.value })} placeholder={DEFAULT_MODEL} autoCapitalize="none" spellCheck={false} required />
                </label>
                <label className="parent-field">
                  <span>识字主题</span>
                  <input className="parent-input" value={topic} onChange={(event) => setTopic(event.target.value)} placeholder="例如：森林动物、日常用品" required />
                </label>
                <p className="parent-hint">每次生成 6 个候选字，内容经家长审核后才会加入字库。</p>
                <button type="submit" className="parent-button parent-button-primary parent-button-full" disabled={loading || !endpoint.trim() || !model.trim() || !apiKey.trim() || !topic.trim()}>
                  {loading ? <LoaderCircle className="parent-icon parent-spinner" aria-hidden="true" /> : <Sparkles className="parent-icon" aria-hidden="true" />}
                  {loading ? '正在生成…' : '生成 6 个待审字'}
                </button>
              </form>
            </div>

            <div role="tabpanel" id={`${panelId}-panel-manual`} aria-labelledby={`${panelId}-tab-manual`} hidden={activeTab !== 'manual'}>
              <form className="parent-form" onSubmit={handleManualAdd}>
                <EntryFields draft={manualDraft} onChange={(field, value) => setManualDraft((draft) => ({ ...draft, [field]: value }))} />
                <button type="submit" className="parent-button parent-button-primary parent-button-full">
                  <Plus className="parent-icon" aria-hidden="true" />加入待审区
                </button>
              </form>
            </div>
          </section>

          <section className="parent-review" aria-labelledby={`${panelId}-review-title`}>
            <div className="parent-review-heading">
              <div>
                <h3 className="parent-section-title" id={`${panelId}-review-title`}>待审核 <span className="parent-count">{pending.length}</span></h3>
                <p className="parent-hint">{validCandidates.length} 个可勾选 · {pending.length - validCandidates.length} 个需修改</p>
              </div>
              <button type="button" className="parent-button parent-button-quiet" onClick={clearPending} disabled={pending.length === 0}>
                <Trash2 className="parent-icon" aria-hidden="true" />清空待审
              </button>
            </div>

            {pending.length === 0 ? (
              <div className="parent-empty">
                <span className="parent-empty-icon"><Sparkles aria-hidden="true" /></span>
                <p className="parent-empty-title">为孩子挑选下一个新字</p>
                <p>生成或手工添加词条后，会先出现在这里。<br />核对内容、勾选确认，再加入正式字库。</p>
              </div>
            ) : (
              <ul className="parent-candidate-list">
                {pending.map((candidate) => {
                  const isEditing = editing?.id === candidate.id;
                  const isSelected = approvedIds.includes(candidate.id);
                  return (
                    <li className={`parent-candidate${isSelected ? ' parent-candidate-selected' : ''}`} key={candidate.id}>
                      <div className="parent-candidate-header">
                        <label className="parent-candidate-choice">
                          <input className="parent-checkbox" type="checkbox" checked={isSelected} disabled={candidate.status !== 'pending' || isEditing} onChange={(event) => setSelectedIds((ids) => event.target.checked ? [...ids, candidate.id] : ids.filter((id) => id !== candidate.id))} aria-label={`选择“${candidate.entry.char || '未填写汉字'}”加入字库`} />
                          <span className="parent-character">{candidate.entry.char || '？'}</span>
                          <span className="parent-reading"><strong>{candidate.entry.pinyin || '待补充拼音'}</strong><small>{CATEGORIES.find(category => category.id === candidate.entry.category)?.label || '未分类'}</small></span>
                        </label>
                        <span className={`parent-badge parent-badge-${candidate.status}`}>
                          {candidate.status === 'pending' ? <Check className="parent-icon" aria-hidden="true" /> : <CircleAlert className="parent-icon" aria-hidden="true" />}
                          {candidate.status === 'pending' ? '校验通过' : candidate.status === 'duplicate' ? '词条重复' : '内容无效'}
                        </span>
                      </div>

                      {candidate.status !== 'pending' && (
                        <ul className="parent-issues" aria-label="未通过校验的原因">
                          {candidate.issues.length > 0 ? candidate.issues.map((issue, index) => <li key={`${index}-${issue}`}>{issue}</li>) : <li>{candidate.status === 'duplicate' ? '与正式字库或其他候选词条重复，请修改或删除。' : '请检查汉字、带调拼音、常用词与释义。'}</li>}
                        </ul>
                      )}

                      {isEditing ? (
                        <form className="parent-edit-form" onSubmit={saveEditing} ref={editorInputRef}>
                          <EntryFields draft={editing.draft} onChange={(field, value) => setEditing((current) => ({ ...current, draft: { ...current.draft, [field]: value } }))} />
                          <div className="parent-card-actions">
                            <button type="submit" className="parent-button parent-button-primary"><Check className="parent-icon" aria-hidden="true" />保存并重新校验</button>
                            <button type="button" className="parent-button parent-button-secondary" onClick={() => setEditing(null)}>取消编辑</button>
                          </div>
                        </form>
                      ) : (
                        <>
                          <dl className="parent-entry-detail">
                            <div><dt>常用词</dt><dd>{candidate.entry.words.join('、') || '待补充常用词'}</dd></div>
                            <div><dt>释义</dt><dd>{candidate.entry.meaning || '待补充适龄释义'}</dd></div>
                          </dl>
                          <div className="parent-card-actions">
                            <button type="button" className="parent-button parent-button-secondary" onClick={() => startEditing(candidate)} aria-label={`编辑“${candidate.entry.char || '未填写汉字'}”的内容`}><Pencil className="parent-icon" aria-hidden="true" />编辑内容</button>
                            <button type="button" className="parent-button parent-button-danger" onClick={() => removeCandidate(candidate)} aria-label={`删除待审词条“${candidate.entry.char || '未填写汉字'}”`}><Trash2 className="parent-icon" aria-hidden="true" />删除</button>
                          </div>
                        </>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        </div>

        <footer className="parent-footer">
          <div className={`parent-feedback${notice.role === 'alert' ? ' parent-feedback-error' : ''}`}>
            <p className="parent-message" role={notice.role} aria-atomic="true">{notice.text}</p>
            {loading && <button type="button" className="parent-button parent-button-secondary" onClick={cancelGeneration}>取消生成</button>}
          </div>
          <div className="parent-footer-main">
            <p className="parent-selection">已选 <strong>{approvedIds.length}</strong> 个<span>正式字库 {dictionary.length} 字</span></p>
            <button type="button" className="parent-button parent-button-primary parent-approve" disabled={approvedIds.length === 0} onClick={approveSelection}>
              <Check className="parent-icon" aria-hidden="true" />确认内容适龄，加入字库（{approvedIds.length}）
            </button>
          </div>
        </footer>
      </section>
    </div>
  );
}
