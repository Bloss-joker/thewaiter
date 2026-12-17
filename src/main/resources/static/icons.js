// Single-colour line icons share a 24-unit grid.
const paths = {
  team:'M15 20v-1a6 5 0 0 0-12 0v1M12.5 7.5a3.5 3.5 0 1 0-7 0 3.5 3.5 0 0 0 7 0ZM16 4.5a3.5 3.5 0 0 1 0 6.5M17 14.5q4 1 4 5',
  logout:'M10 4H4v16h6M15 7l5 5-5 5M20 12H9',
  paper:'M5 3h9l5 5v13H5ZM14 3v6h5M9 13h6M9 17h5',
  send:'m21 3-6 18-4-8-8-4Zm0 0L11 13',
  phone:'M7 3H4Q2 3 3 8a18 18 0 0 0 13 13q5 1 5-1v-4l-5-2-2 2q-4-2-6-6l2-2Z',
  mute:'M4 4l16 16M8 8v3a4 4 0 0 0 6 3M16 11V6a4 4 0 0 0-7-2M4 11a8 8 0 0 0 13 6M20 11l-1 3M12 19v3',
  mic:'M8 6a4 4 0 1 1 8 0v5a4 4 0 0 1-8 0ZM4 11a8 8 0 0 0 16 0M12 19v3',
  school:'M2 9l10-5 10 5-10 5ZM5 11v5q7 6 14 0v-5M22 9v6',
  lock:'M5 10h14v11H5zM8 10V7a4 4 0 1 1 8 0v3M12 14v3',
  speaker:'M3 9h5l11-5v15L8 14H3ZM5 14l2 6h3l-1.6-6M22 9v5',
  refresh:'M20 10a8 8 0 1 0-1 7M20 4v6h-6',
  globe:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0ZM2 12h20M12 2q-9 10 0 20 9-10 0-20Z',
  search: 'M21 21l-5-5 M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 0 1 15 0',
  down:'m6 9 6 6 6-6', plus:'M5 12h14M12 5v14',close:'M6 6l12 12M6 18 18 6',
  case:'M5 7h14q2 0 2 2v9q0 2-2 2H5q-2 0-2-2V9q0-2 2-2ZM8 7V5q0-2 2-2h4q2 0 2 2v2M3 12q9 4 18 0M12 13v2',
  user:'M19 21v-1a7 5 0 0 0-14 0v1M16 7a4 4 0 1 0-8 0 4 4 0 0 0 8 0Z',
  info:'M21 12a9 9 0 1 0-18 0 9 9 0 0 0 18 0ZM12 16v-5M12 7.5v.1',
  bookmark:'M5 5Q5 3 7 3H17Q19 3 19 5V21L12 16.5 5 21Z',
  grid:'M3 3h7v7H3ZM14 3h7v7h-7ZM3 14h7v7H3ZM14 14h7v7h-7Z',
  list:'M3 5h2M3 12h2M3 19h2M9 5h12M9 12h12M9 19h12',
  sort:'M8 4v16m-4-4 4 4 4-4M16 20V4l4 4M16 4l-4 4',
  game:'M7 6h10q3 0 4 6l1 5c.3 3-2.5 4-4.4 2L15 16H9l-2.6 3c-2 2-4.7 1-4.4-2l1-5q1-6 4-6ZM6 11h4M8 9v4M15 12h.1M17.5 10h.1',
  tv:'M5 7h14q2 0 2 2v9q0 2-2 2H5q-2 0-2-2V9q0-2 2-2ZM8 3l4 4 4-4M9 12v2M15 12v2',
  film:'M3 10h18v8q0 2-2 2H5q-2 0-2-2ZM3 10l-.8-4 17.7-3.5.8 4ZM8 9l-3-3M14 8l-3-3M20 6.5l-3-3',
  book:'M12 6Q8 3 2 5v14q6-2 10 1 4-3 10-1V5q-6-2-10 1v14',
  magic:'M10 3q1 8 8 9-7 1-8 9-1-8-8-9 7-1 8-9ZM19 2v6M16 5h6M19 16v5M16.5 18.5h5',
  dots:'M5 12v.1M12 12v.1M19 12v.1',
  pin:'M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 0 1 16 0ZM15 10a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z',
  heart:'M20.8 5.7c-2.4-2.9-6.7-2.4-8.8.6-2.1-3-6.4-3.5-8.8-.6C-.5 10.6 4 15.4 12 21c8-5.6 12.5-10.4 8.8-15.3Z',
  message:'M21.5 11.6a9.5 8.7 0 0 1-12.8 8L3 21l1.3-5A9.5 8.7 0 1 1 21.5 11.6Z',
  check:'m4 12 5 5 11-11', left:'m14 6-6 6 6 6',right:'m10 6 6 6-6 6',
  share:'M10 13q2.6 3.3 6.2.5l4-4a4.4 4.4 0 0 0-6.3-6.2L11.6 6M14 11q-2.6-3.3-6.2-.5l-4 4a4.4 4.4 0 0 0 6.3 6.2l2.3-2.7',
  pencil:'m3 21 5-1L21 7l-4-4L4 16ZM14 6l4 4',
  trash:'M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7M14 10v7',
}
export function icon(name) {
  return '<svg class="line '+({search:"lens",close:"cross"}[name]||name)+'" viewBox="0 0 24 24" aria-hidden="true"><path d="'+paths[name]+'"/></svg>'
}
function sprite(sheet,id,cls) {
  return '<svg class="'+cls+'" aria-hidden="true"><use href="/assets/'+sheet+'.svg#'+id+'"/></svg>'
}
export const avatar = id => sprite('avatars','a'+id,'avatar')
export const item = id => sprite(id>=6?'more-items':'items','i'+id,'pixel')
export const coin = sprite('items','coin','coin')
