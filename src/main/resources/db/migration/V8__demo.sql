-- feat/demo-data: demo institutes (Vertex Academy, Prism Tuition) are rebuilt every night by
-- demo/DemoDataService. Only institutes with demo = TRUE are ever cleared.
ALTER TABLE institute
    ADD COLUMN demo BOOLEAN NOT NULL DEFAULT FALSE AFTER active;

-- A few approved drafts in the demo institute are written in advance, not by the AI. They are
-- marked, shown as "Demo example" and not counted in the daily AI limit.
ALTER TABLE ai_draft
    ADD COLUMN demo_example BOOLEAN NOT NULL DEFAULT FALSE AFTER status;
