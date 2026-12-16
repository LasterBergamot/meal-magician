@import hu.lasterbergamot.mealmagician.assistant.internal.ErrorNotice
@import hu.lasterbergamot.mealmagician.shared.web.ViewContext

@param ViewContext ctx
@param ErrorNotice notice
<%-- Replaces one suggested recipe in the pick sheet or under an occasion's menu when it could not
     become a meal (#229): Drive did not answer, the file is gone, or its meal is archived. The other
     suggestions stay, because asking the wizard again costs time and allowance. --%>
<li>
  @template.assistant._error(ctx = ctx, notice = notice)
</li>
