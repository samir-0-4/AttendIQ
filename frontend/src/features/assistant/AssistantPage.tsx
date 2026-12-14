import React, { useState } from 'react';
import { Bot, Send, Sparkles } from 'lucide-react';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { Button, Card, PageHeader } from '../../components/ui/Primitives';

interface Message {
  role: 'user' | 'assistant';
  text: string;
  toolsUsed?: string[];
  llmEnhanced?: boolean;
}

const DEFAULT_SUGGESTIONS = [
  'What is my current attendance?',
  'Which subject has my lowest attendance?',
  'How many classes do I need to attend to reach 75%?',
  'What classes do I have tomorrow?',
  'Why was my excuse letter rejected?',
  'Which students are at risk in my assigned class?',
];

export function AssistantPage() {
  const [messages, setMessages] = useState<Message[]>([
    {
      role: 'assistant',
      text: 'Ask about your verified attendance percentage, subject breakdown, recovery plan, upcoming classes, excuse status, or authorized class risk summary.',
    },
  ]);
  const [input, setInput] = useState('');
  const [loading, setLoading] = useState(false);

  const sendQuestion = async (question: string) => {
    const trimmed = question.trim();
    if (!trimmed || loading) return;
    setMessages((prev) => [...prev, { role: 'user', text: trimmed }]);
    setInput('');
    setLoading(true);
    try {
      const reply = unwrap<{
        answer: string;
        toolsUsed: string[];
        llmEnhanced: boolean;
      }>(await api.post('/assistant/ask', { question: trimmed }));
      setMessages((prev) => [
        ...prev,
        {
          role: 'assistant',
          text: reply.answer,
          toolsUsed: reply.toolsUsed,
          llmEnhanced: reply.llmEnhanced,
        },
      ]);
    } catch (err) {
      setMessages((prev) => [
        ...prev,
        { role: 'assistant', text: extractErrorMessage(err, 'Unable to reach assistant.') },
      ]);
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    sendQuestion(input);
  };

  return (
    <div className="mx-auto max-w-4xl">
      <PageHeader
        title="AI Attendance Assistant"
        description="Grounded exclusively in role-authorized, deterministic backend records."
      />

      <Card className="flex h-[560px] flex-col overflow-hidden">
        <div className="flex-1 space-y-4 overflow-y-auto p-5">
          {messages.map((m, idx) => (
            <div key={idx} className={`flex ${m.role === 'user' ? 'justify-end' : 'justify-start'}`}>
              <div
                className={`max-w-[82%] rounded-xl px-4 py-3 text-sm leading-relaxed ${
                  m.role === 'user'
                    ? 'bg-brand-600 text-white'
                    : 'border border-slate-200 bg-slate-50 text-slate-900 dark:border-slate-800 dark:bg-slate-950 dark:text-slate-100'
                }`}
              >
                <div className="whitespace-pre-wrap">{m.text}</div>
                {m.toolsUsed && m.toolsUsed.length > 0 && (
                  <div className="mt-2 flex flex-wrap items-center gap-1.5 border-t border-slate-200/70 pt-2 text-[11px] text-slate-500 dark:border-slate-800">
                    <Bot className="h-3 w-3" />
                    <span>Verified tools: {m.toolsUsed.join(', ')}</span>
                    {m.llmEnhanced && (
                      <span className="inline-flex items-center gap-1 text-brand-600">
                        <Sparkles className="h-3 w-3" /> LLM formatted
                      </span>
                    )}
                  </div>
                )}
              </div>
            </div>
          ))}
          {loading && (
            <div className="text-xs text-slate-500">Checking authorized records...</div>
          )}
        </div>

        <div className="border-t border-slate-200 bg-slate-50/60 px-4 py-2.5 dark:border-slate-800 dark:bg-slate-950/60">
          <div className="mb-2 flex flex-wrap gap-1.5">
            {DEFAULT_SUGGESTIONS.map((q) => (
              <button
                key={q}
                type="button"
                onClick={() => sendQuestion(q)}
                className="rounded-md border border-slate-200 bg-white px-2.5 py-1 text-xs text-slate-600 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300"
              >
                {q}
              </button>
            ))}
          </div>
          <form onSubmit={handleSubmit} className="flex gap-2">
            <input
              value={input}
              onChange={(e) => setInput(e.target.value)}
              placeholder="Ask about your attendance, timetable, or excuses..."
              className="flex-1 rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-sm focus:border-brand-600 focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-white"
            />
            <Button type="submit" disabled={loading || !input.trim()}>
              <Send className="h-4 w-4" /> Send
            </Button>
          </form>
        </div>
      </Card>
    </div>
  );
}
