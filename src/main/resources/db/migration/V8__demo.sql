-- feat/demo-data: demo institutes (Vertex Academy, Prism Tuition) are rebuilt every night by
-- demo/DemoDataService. Only institutes with demo = TRUE are ever cleared.
ALTER TABLE institute
    ADD COLUMN demo BOOLEAN NOT NULL DEFAULT FALSE AFTER active;
