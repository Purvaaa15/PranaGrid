import io
from pypdf import PdfReader


def extract_pdf_text(data: bytes) -> str:
    """Extracts text from PDF bytes using pypdf."""
    reader = PdfReader(io.BytesIO(data))
    pages = []
    for page in reader.pages:
        txt = page.extract_text() or ""
        if txt.strip():
            pages.append(txt.strip())
    return "\n\n".join(pages)
