"""Coordinate a frozen reading cursor, one approval and one cancellable explanation."""

from dataclasses import dataclass, field
from threading import Event, RLock, Thread

from .context_ai import ExplanationCancelled, ExplanationError, ExplanationSettings, explain_paragraph
from .context_settings import ai_options


@dataclass(eq=False)
class Explanation:
    index: int
    paragraph: str
    settings: ExplanationSettings
    cancel: Event = field(default_factory=Event)
    running: bool = False
    resume_after: bool = False


class ContextSession:
    def __init__(self, narrator, notify, explain=explain_paragraph):
        self.narrator = narrator
        self.notify = notify
        self.explain = explain
        self.lock = RLock()
        self.pending = None
        self.enabled = False

    def start(self, index):
        with self.lock:
            if self.enabled:
                raise ValueError("La lectura local ya está abierta. Usa Continuar o Salir.")
            if self.pending:
                raise ValueError("Espera a que termine la cancelación.")
            self.narrator.start(index)
            self.enabled = True

    def request(self, preferences):
        with self.lock:
            if not self.enabled:
                raise ValueError("Inicia la lectura local. El lector externo no confirma párrafos terminados.")
            if self.pending:
                raise ValueError("Ya hay una explicación en curso.")
            settings = ExplanationSettings(**ai_options(preferences))
            external = settings.is_external
            index, text = self.narrator.hold_last()
            job = self.pending = Explanation(index, text, settings)
            if external:
                self.notify("context_consent", job)
            else:
                self._start_job(job, None)

    def authorize(self, job, accepted):
        with self.lock:
            if self.pending is not job or job.running:
                return
            if accepted:
                self._start_job(job, job.settings.destination)
            else:
                self.cancel()

    def _start_job(self, job, destination):
        job.running = True
        self.notify("state", "Preparando la explicación del párrafo " + str(job.index + 1))
        Thread(target=self._run, args=(job, destination), daemon=True).start()

    def _run(self, job, destination):
        status = "Explicación terminada. Pulsa Continuar para volver al libro."
        try:
            answer = self.explain(job.paragraph, job.settings, job.cancel,
                                  approved_destination=destination)
            if not job.cancel.is_set():
                self.notify("log", "Explicación · " + answer)
                self.narrator.speak_secondary(answer, job.cancel)
        except ExplanationCancelled:
            pass
        except (ExplanationError, ValueError, OSError, RuntimeError) as error:
            status = str(error) + " · Puedes volver con Continuar."
        finally:
            with self.lock:
                if self.pending is job:
                    self.pending = None
                    if job.resume_after and self.enabled:
                        self.narrator.resume()
                        self.notify("state", "Lectura reanudada.")
                    elif self.enabled:
                        self.notify("state", "Explicación cancelada. Pulsa Continuar." if job.cancel.is_set() else status)

    def cancel(self, resume=False):
        with self.lock:
            job = self.pending
            if job is not None:
                job.cancel.set()
                job.resume_after = resume
                self.notify("context_dismiss", job)
                if job.running:
                    return
                self.pending = None
                self.notify("state", "Explicación cancelada. Pulsa Continuar.")
            if resume and self.enabled:
                self.narrator.resume()

    def stop(self):
        with self.lock:
            self.enabled = False
            self.cancel()
            self.narrator.stop()
